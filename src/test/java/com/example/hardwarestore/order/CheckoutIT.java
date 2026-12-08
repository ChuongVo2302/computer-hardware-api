package com.example.hardwarestore.order;

import com.example.hardwarestore.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Checkout and order endpoints over real HTTP + real PostgreSQL.
 * Every test registers new customers and creates its own products, so stock numbers are known.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CheckoutIT {

    private static final String SHIPPING = """
            {"recipientName": "Jane Doe", "phone": "+84 912 345 678",
             "addressLine": "1 Main Street", "city": "Hanoi", "note": "Call before delivery"}
            """;

    private static String adminToken; // logging in hashes a password (slow), so do it once for the class
    private static long categoryId;
    private static long brandId;

    @Autowired
    private MockMvc mockMvc;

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
                    "{\"name\": \"Order Category %s\"}".formatted(suffix)).andExpect(status().isCreated()));
            brandId = idOf(as(adminToken, post("/api/v1/brands"),
                    "{\"name\": \"Order Brand %s\"}".formatted(suffix)).andExpect(status().isCreated()));
        }
    }

    // ---------- security ----------

    @Test
    void ordersWithoutTokenReturn401() throws Exception {
        mockMvc.perform(get("/api/v1/orders")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminCannotCheckoutAndCustomerCannotUseAdminOrders() throws Exception {
        as(adminToken, post("/api/v1/orders/checkout"), SHIPPING).andExpect(status().isForbidden());
        as(registerCustomer(), get("/api/v1/admin/orders"), null).andExpect(status().isForbidden());
    }

    // ---------- checkout ----------

    @Test
    void checkoutCreatesOrderTakesStockAndEmptiesCart() throws Exception {
        String token = registerCustomer();
        TestProduct gpu = createProduct("500.00", 5);
        TestProduct ram = createProduct("49.99", 10);
        addToCart(token, gpu.id(), 2);
        addToCart(token, ram.id(), 1);

        String body = checkout(token)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.orderCode").value(matchesPattern("HS-\\d{6}-[A-Z2-9]{8}")))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].unitPrice").value(500.00))
                .andExpect(jsonPath("$.totalQuantity").value(3))
                .andExpect(jsonPath("$.totalAmount").value(1049.99))
                .andExpect(jsonPath("$.shipping.city").value("Hanoi"))
                .andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(body, "$.orderCode");

        as(token, get("/api/v1/cart"), null).andExpect(jsonPath("$.items.length()").value(0));
        expectStock(gpu, 3);
        expectStock(ram, 9);

        // a later price change does not touch the order
        as(adminToken, put("/api/v1/products/" + gpu.id()), productJson(gpu.suffix(), "999.00", 3))
                .andExpect(status().isOk());
        as(token, get("/api/v1/orders/" + code), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].unitPrice").value(500.00))
                .andExpect(jsonPath("$.totalAmount").value(1049.99));

        as(token, get("/api/v1/orders"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].orderCode").value(code));
    }

    @Test
    void checkoutRefusesEmptyCartAndMissingShipping() throws Exception {
        String token = registerCustomer();

        checkout(token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Your cart is empty"));
        as(token, post("/api/v1/orders/checkout"), "{\"phone\": \"abc\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.recipientName").exists())
                .andExpect(jsonPath("$.fieldErrors.phone").value("must be a valid phone number"))
                .andExpect(jsonPath("$.fieldErrors.city").exists());
    }

    @Test
    void checkoutRefusesWhenStockDroppedAfterAddingToCart() throws Exception {
        String token = registerCustomer();
        TestProduct gpu = createProduct("500.00", 5);
        addToCart(token, gpu.id(), 3);
        as(adminToken, patch("/api/v1/products/%d/stock".formatted(gpu.id())), "{\"stockQuantity\": 2}")
                .andExpect(status().isOk());

        checkout(token)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("only 2 of")));

        // nothing changed: the customer can fix the cart and try again
        expectStock(gpu, 2);
        as(token, get("/api/v1/cart"), null).andExpect(jsonPath("$.items[0].quantity").value(3));
        as(token, get("/api/v1/orders"), null).andExpect(jsonPath("$.totalElements").value(0));
    }

    // ---------- cancel ----------

    @Test
    void customerCancelsUnpaidOrderAndStockComesBack() throws Exception {
        String token = registerCustomer();
        TestProduct gpu = createProduct("500.00", 5);
        addToCart(token, gpu.id(), 2);
        String code = placeOrder(token);
        expectStock(gpu, 3);

        as(token, post("/api/v1/orders/%s/cancel".formatted(code)), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        expectStock(gpu, 5);

        // cancelling twice must not give the stock back twice
        as(token, post("/api/v1/orders/%s/cancel".formatted(code)), null).andExpect(status().isConflict());
        expectStock(gpu, 5);
    }

    @Test
    void customerCannotSeeOrCancelAnotherCustomersOrder() throws Exception {
        String alice = registerCustomer();
        String bob = registerCustomer();
        addToCart(alice, createProduct("10.00", 5).id(), 1);
        String code = placeOrder(alice);

        as(bob, get("/api/v1/orders/" + code), null).andExpect(status().isNotFound());
        as(bob, post("/api/v1/orders/%s/cancel".formatted(code)), null).andExpect(status().isNotFound());
        as(alice, get("/api/v1/orders/" + code), null).andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));
    }

    // ---------- admin ----------

    @Test
    void adminMovesPaidOrderThroughShipping() throws Exception {
        String token = registerCustomer();
        addToCart(token, createProduct("10.00", 5).id(), 1);
        String code = placeOrder(token);
        String statusUrl = "/api/v1/admin/orders/%s/status".formatted(code);

        // PAID is set only by a payment, not by hand
        as(adminToken, patch(statusUrl), "{\"status\": \"PAID\"}").andExpect(status().isBadRequest());
        as(adminToken, patch(statusUrl), "{\"status\": \"SHIPPING\"}").andExpect(status().isConflict());

        markPaid(token, code);
        as(token, post("/api/v1/orders/%s/cancel".formatted(code)), null).andExpect(status().isConflict());
        as(adminToken, get("/api/v1/admin/orders?status=PAID&size=100"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].orderCode").value(hasItem(code)));

        as(adminToken, patch(statusUrl), "{\"status\": \"SHIPPING\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHIPPING"));
        as(adminToken, patch(statusUrl), "{\"status\": \"DELIVERED\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));
        as(token, get("/api/v1/orders/" + code), null).andExpect(jsonPath("$.status").value("DELIVERED"));

        as(adminToken, patch(statusUrl), "{\"status\": \"SHIPPED\"}").andExpect(status().isBadRequest());
        as(adminToken, get("/api/v1/admin/orders/HS-000000-NOTFOUND"), null).andExpect(status().isNotFound());
    }

    // ---------- helpers ----------

    private record TestProduct(long id, String slug, String suffix) {
    }

    /** Pays through the real flow: start a payment, then the (mock) provider reports success. */
    private void markPaid(String token, String code) throws Exception {
        String body = as(token, post("/api/v1/payments"), "{\"orderCode\": \"%s\", \"method\": \"CARD\"}".formatted(code))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        mockMvc.perform(post("/api/v1/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Webhook-Secret", "dev-webhook-secret")
                        .content("{\"transactionId\": \"%s\", \"status\": \"SUCCEEDED\"}"
                                .formatted(JsonPath.<String>read(body, "$.transactionId"))))
                .andExpect(status().isOk());
    }

    private void expectStock(TestProduct product, int stock) throws Exception {
        mockMvc.perform(get("/api/v1/products/" + product.slug()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockQuantity").value(stock));
    }

    private String placeOrder(String token) throws Exception {
        String body = checkout(token).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.orderCode");
    }

    private ResultActions checkout(String token) throws Exception {
        return as(token, post("/api/v1/orders/checkout"), SHIPPING);
    }

    private void addToCart(String token, long productId, int quantity) throws Exception {
        as(token, post("/api/v1/cart/items"), "{\"productId\": %d, \"quantity\": %d}".formatted(productId, quantity))
                .andExpect(status().isOk());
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
                                {"email": "order-%s@example.com", "password": "secret123", "fullName": "Buyer"}
                                """.formatted(randomSuffix())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private TestProduct createProduct(String price, int stock) throws Exception {
        String suffix = randomSuffix();
        String body = as(adminToken, post("/api/v1/products"), productJson(suffix, price, stock))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new TestProduct(((Number) JsonPath.read(body, "$.id")).longValue(), JsonPath.read(body, "$.slug"), suffix);
    }

    private static String productJson(String suffix, String price, int stock) {
        return """
                {"sku": "ORD-%1$s", "name": "Order Part %1$s", "price": %2$s, "stockQuantity": %3$d,
                 "categoryId": %4$d, "brandId": %5$d}
                """.formatted(suffix, price, stock, categoryId, brandId);
    }

    private static long idOf(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private static String randomSuffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
