package com.example.hardwarestore.payment;

import com.example.hardwarestore.TestcontainersConfiguration;
import com.example.hardwarestore.order.OrderExpiryJob;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Paying for orders over real HTTP + real PostgreSQL, with the mock provider:
 * the test plays the provider's part by calling the webhook itself.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PaymentWebhookIT {

    private static final String SHIPPING = """
            {"recipientName": "Jane Doe", "phone": "+84 912 345 678", "addressLine": "1 Main Street", "city": "Hanoi"}
            """;
    private static final String WEBHOOK_SECRET = "dev-webhook-secret"; // default in application.yml

    private static String adminToken;
    private static long categoryId;
    private static long brandId;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private OrderExpiryJob orderExpiryJob;

    @BeforeEach
    void setUpCatalogOnce() throws Exception {
        if (adminToken == null) {
            String body = mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"email": "admin@hardwarestore.local", "password": "Admin@12345"}
                                    """))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            adminToken = JsonPath.read(body, "$.accessToken");
            String suffix = randomSuffix();
            categoryId = idOf(as(adminToken, post("/api/v1/categories"),
                    "{\"name\": \"Pay Category %s\"}".formatted(suffix)));
            brandId = idOf(as(adminToken, post("/api/v1/brands"),
                    "{\"name\": \"Pay Brand %s\"}".formatted(suffix)));
        }
    }

    // ---------- security ----------

    @Test
    void paymentsNeedCustomerTokenAndWebhookNeedsSecret() throws Exception {
        mockMvc.perform(get("/api/v1/payments/HS-000000-NOTFOUND")).andExpect(status().isUnauthorized());
        as(adminToken, post("/api/v1/payments"), "{\"orderCode\": \"HS-1\", \"method\": \"CARD\"}")
                .andExpect(status().isForbidden());

        String webhookBody = "{\"transactionId\": \"MOCK-x\", \"status\": \"SUCCEEDED\"}";
        mockMvc.perform(post("/api/v1/payments/webhook").contentType(MediaType.APPLICATION_JSON).content(webhookBody))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/payments/webhook").contentType(MediaType.APPLICATION_JSON).content(webhookBody)
                        .header("X-Webhook-Secret", "wrong"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid webhook secret"));
    }

    // ---------- happy path ----------

    @Test
    void successfulPaymentMakesOrderPaid() throws Exception {
        String token = registerCustomer();
        TestProduct gpu = createProduct("500.00", 5);
        String code = placeOrder(token, gpu, 2);

        String tx = startPayment(token, code)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.amount").value(1000.00))
                .andExpect(jsonPath("$.method").value("CARD"))
                .andExpect(jsonPath("$.checkoutUrl").value(startsWith("https://")))
                .andReturn().getResponse().getContentAsString();
        String transactionId = JsonPath.read(tx, "$.transactionId");

        // one payment per order
        startPayment(token, code).andExpect(status().isConflict());

        webhook(transactionId, "SUCCEEDED", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        as(token, get("/api/v1/orders/" + code), null).andExpect(jsonPath("$.status").value("PAID"));
        as(token, get("/api/v1/payments/" + code), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.paidAt").value(notNullValue()));
        expectStock(gpu, 3);

        // the provider sends the same webhook again, or a contradicting one: nothing changes
        webhook(transactionId, "SUCCEEDED", null).andExpect(status().isOk());
        webhook(transactionId, "FAILED", "late").andExpect(jsonPath("$.status").value("SUCCEEDED"));
        as(token, get("/api/v1/orders/" + code), null).andExpect(jsonPath("$.status").value("PAID"));
        expectStock(gpu, 3);

        // a paid order cannot be cancelled any more
        as(token, post("/api/v1/orders/%s/cancel".formatted(code)), null).andExpect(status().isConflict());
    }

    // ---------- failures ----------

    @Test
    void failedPaymentCancelsOrderAndGivesStockBack() throws Exception {
        String token = registerCustomer();
        TestProduct gpu = createProduct("500.00", 5);
        String code = placeOrder(token, gpu, 2);
        String transactionId = startPaymentAndGetTransaction(token, code);
        expectStock(gpu, 3);

        webhook(transactionId, "FAILED", "Card declined")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureReason").value("Card declined"));

        as(token, get("/api/v1/orders/" + code), null).andExpect(jsonPath("$.status").value("CANCELLED"));
        expectStock(gpu, 5);
        startPayment(token, code).andExpect(status().isConflict());
    }

    @Test
    void customerCannotPayOrSeeAnotherCustomersPayment() throws Exception {
        String alice = registerCustomer();
        String bob = registerCustomer();
        String code = placeOrder(alice, createProduct("10.00", 5), 1);

        startPayment(bob, code).andExpect(status().isNotFound());
        startPaymentAndGetTransaction(alice, code);
        as(bob, get("/api/v1/payments/" + code), null).andExpect(status().isNotFound());
        as(alice, get("/api/v1/payments/" + code), null).andExpect(status().isOk());
    }

    @Test
    void webhookRejectsUnknownTransactionAndBadBody() throws Exception {
        webhook("MOCK-does-not-exist", "SUCCEEDED", null).andExpect(status().isNotFound());
        webhookRaw("{\"transactionId\": \"MOCK-1\", \"status\": \"MAYBE\"}").andExpect(status().isBadRequest());
        webhookRaw("not json").andExpect(status().isBadRequest());
    }

    // ---------- timeout ----------

    @Test
    void unpaidOrderExpiresAndLatePaymentDoesNotReviveIt() throws Exception {
        String token = registerCustomer();
        TestProduct gpu = createProduct("500.00", 5);
        String code = placeOrder(token, gpu, 2);
        String transactionId = startPaymentAndGetTransaction(token, code);

        // pretend the order was placed an hour ago, then let the scheduled job run
        jdbcTemplate.update("UPDATE orders SET created_at = now() - interval '1 hour' WHERE order_code = ?", code);
        orderExpiryJob.cancelExpiredOrders();

        as(token, get("/api/v1/orders/" + code), null).andExpect(jsonPath("$.status").value("CANCELLED"));
        expectStock(gpu, 5);

        // the money still arrives: it is recorded (for a refund), but the order stays cancelled
        webhook(transactionId, "SUCCEEDED", null).andExpect(jsonPath("$.status").value("SUCCEEDED"));
        as(token, get("/api/v1/orders/" + code), null).andExpect(jsonPath("$.status").value("CANCELLED"));
        expectStock(gpu, 5);
    }

    // ---------- helpers ----------

    private record TestProduct(long id, String slug) {
    }

    private String startPaymentAndGetTransaction(String token, String code) throws Exception {
        String body = startPayment(token, code).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.transactionId");
    }

    private ResultActions startPayment(String token, String code) throws Exception {
        return as(token, post("/api/v1/payments"), "{\"orderCode\": \"%s\", \"method\": \"CARD\"}".formatted(code));
    }

    private ResultActions webhook(String transactionId, String status, String reason) throws Exception {
        String reasonJson = reason == null ? "" : ", \"failureReason\": \"%s\"".formatted(reason);
        return webhookRaw("{\"transactionId\": \"%s\", \"status\": \"%s\"%s}".formatted(transactionId, status, reasonJson));
    }

    private ResultActions webhookRaw(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/payments/webhook")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Webhook-Secret", WEBHOOK_SECRET)
                .content(body));
    }

    private void expectStock(TestProduct product, int stock) throws Exception {
        mockMvc.perform(get("/api/v1/products/" + product.slug()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockQuantity").value(stock));
    }

    private String placeOrder(String token, TestProduct product, int quantity) throws Exception {
        as(token, post("/api/v1/cart/items"), "{\"productId\": %d, \"quantity\": %d}".formatted(product.id(), quantity))
                .andExpect(status().isOk());
        String body = as(token, post("/api/v1/orders/checkout"), SHIPPING)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.orderCode");
    }

    private ResultActions as(String token, MockHttpServletRequestBuilder request, String json) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mockMvc.perform(request);
    }

    private String registerCustomer() throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "pay-%s@example.com", "password": "secret123", "fullName": "Payer"}
                                """.formatted(randomSuffix())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private TestProduct createProduct(String price, int stock) throws Exception {
        String suffix = randomSuffix();
        String body = as(adminToken, post("/api/v1/products"), """
                {"sku": "PAY-%1$s", "name": "Pay Part %1$s", "price": %2$s, "stockQuantity": %3$d,
                 "categoryId": %4$d, "brandId": %5$d}
                """.formatted(suffix, price, stock, categoryId, brandId))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new TestProduct(((Number) JsonPath.read(body, "$.id")).longValue(), JsonPath.read(body, "$.slug"));
    }

    private static long idOf(ResultActions result) throws Exception {
        String body = result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private static String randomSuffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
