package com.example.hardwarestore;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole buying journey in one story, over real HTTP + real PostgreSQL, the way a client app would call the API:
 * <ol>
 *   <li>the admin puts two new parts on sale (in the seeded GPU and CPU categories)</li>
 *   <li>a customer registers, logs in, finds the parts and fills a cart</li>
 *   <li>the customer checks out and pays; the payment provider confirms through the webhook</li>
 *   <li>the admin ships the order and marks it delivered; the customer sees every step</li>
 * </ol>
 * Feature-level edge cases live in the per-feature ITs; this test proves the pieces fit together.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class BuyingJourneyIT {

    private static final String WEBHOOK_SECRET = "dev-webhook-secret"; // default in application.yml

    @Autowired
    private MockMvc mockMvc;

    @Test
    void customerBuysPartsPaysAndReceivesTheOrder(CapturedOutput output) throws Exception {
        String run = UUID.randomUUID().toString().substring(0, 8);

        // ---------- 1. the admin stocks the shop ----------
        String admin = tokenOf(login("admin@hardwarestore.local", "Admin@12345").andExpect(status().isOk()));
        long gpuCategory = idWithSlug(get("/api/v1/categories"), "gpu");
        long cpuCategory = idWithSlug(get("/api/v1/categories"), "cpu");
        long nvidia = idWithSlug(get("/api/v1/brands"), "nvidia");
        long amd = idWithSlug(get("/api/v1/brands"), "amd");

        createProduct(admin, "JOURNEY-GPU-" + run, "Journey RTX Card " + run, "599.99", 10, gpuCategory, nvidia);
        createProduct(admin, "JOURNEY-CPU-" + run, "Journey Ryzen Chip " + run, "249.50", 5, cpuCategory, amd);

        // ---------- 2. a new customer signs up and logs in ----------
        String email = "journey-%s@example.com".formatted(run);
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email": "%s", "password": "secret123", "fullName": "Journey Buyer"}
                        """.formatted(email)))
                .andExpect(status().isCreated());
        String login = login(email, "secret123")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String customer = JsonPath.read(login, "$.accessToken");
        String refreshToken = JsonPath.read(login, "$.refreshToken");

        as(customer, get("/api/v1/users/me"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        // ---------- 3. browsing needs no login ----------
        String gpuSearch = mockMvc.perform(get("/api/v1/products")
                        .param("category", "gpu").param("brand", "nvidia")
                        .param("q", run).param("maxPrice", "700").param("sort", "price,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andReturn().getResponse().getContentAsString();
        String gpuSlug = JsonPath.read(gpuSearch, "$.content[0].slug");
        long gpuId = idOfProduct(gpuSlug);
        long cpuId = idOfProduct("journey-ryzen-chip-" + run);

        // ---------- 4. fill the cart ----------
        addToCart(customer, gpuId, 1);
        addToCart(customer, gpuId, 1); // adding the same part again merges the lines
        String cart = addToCart(customer, cpuId, 1);
        long cpuItemId = ((Number) JsonPath.<List<Number>>read(cart,
                "$.items[?(@.productId == %d)].id".formatted(cpuId)).getFirst()).longValue();

        as(customer, patch("/api/v1/cart/items/" + cpuItemId), "{\"quantity\": 2}")
                .andExpect(status().isOk());
        as(customer, get("/api/v1/cart"), null)
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalQuantity").value(4))
                .andExpect(jsonPath("$.subtotal").value(1698.98)); // 2 x 599.99 + 2 x 249.50

        // the access token is short-lived: the app swaps the refresh token for a new pair and carries on
        String refreshed = mockMvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\": \"%s\"}".formatted(refreshToken)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        customer = JsonPath.read(refreshed, "$.accessToken");
        refreshToken = JsonPath.read(refreshed, "$.refreshToken");

        // ---------- 5. checkout ----------
        String order = as(customer, post("/api/v1/orders/checkout"), """
                {"recipientName": "Journey Buyer", "phone": "+84 912 345 678",
                 "addressLine": "1 Main Street", "city": "Hanoi"}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.totalAmount").value(1698.98))
                .andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(order, "$.orderCode");

        as(customer, get("/api/v1/cart"), null).andExpect(jsonPath("$.items.length()").value(0));
        expectStock(gpuSlug, 8);

        // ---------- 6. pay ----------
        String payment = as(customer, post("/api/v1/payments"),
                "{\"orderCode\": \"%s\", \"method\": \"CARD\"}".formatted(code))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(1698.98))
                .andReturn().getResponse().getContentAsString();
        String transactionId = JsonPath.read(payment, "$.transactionId");

        // the customer pays on the provider's page; the provider then calls our webhook
        mockMvc.perform(post("/api/v1/payments/webhook").contentType(MediaType.APPLICATION_JSON)
                        .header("X-Webhook-Secret", WEBHOOK_SECRET)
                        .content("{\"transactionId\": \"%s\", \"status\": \"SUCCEEDED\"}".formatted(transactionId)))
                .andExpect(status().isOk());

        as(customer, get("/api/v1/orders/" + code), null).andExpect(jsonPath("$.status").value("PAID"));
        as(customer, get("/api/v1/payments/" + code), null).andExpect(jsonPath("$.status").value("SUCCEEDED"));
        // the confirmation "email" is sent only after the payment was committed
        assertThat(output).contains("[mock email]", "order %s is being prepared".formatted(code));

        // ---------- 7. the admin ships it ----------
        as(admin, get("/api/v1/admin/orders?status=PAID&size=100"), null)
                .andExpect(jsonPath("$.content[*].orderCode").value(hasItem(code)));
        String statusUrl = "/api/v1/admin/orders/%s/status".formatted(code);
        as(admin, patch(statusUrl), "{\"status\": \"SHIPPING\"}").andExpect(status().isOk());
        as(customer, get("/api/v1/orders/" + code), null).andExpect(jsonPath("$.status").value("SHIPPING"));
        as(admin, patch(statusUrl), "{\"status\": \"DELIVERED\"}").andExpect(status().isOk());

        // ---------- 8. the customer sees the finished order, then logs out ----------
        as(customer, get("/api/v1/orders"), null)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].orderCode").value(code))
                .andExpect(jsonPath("$.content[0].status").value("DELIVERED"));
        expectStock(gpuSlug, 8);
        expectStock("journey-ryzen-chip-" + run, 3);

        mockMvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\": \"%s\"}".formatted(refreshToken)))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\": \"%s\"}".formatted(refreshToken)))
                .andExpect(status().isUnauthorized());
    }

    // ---------- helpers ----------

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password)));
    }

    private void createProduct(String admin, String sku, String name, String price, int stock,
                               long categoryId, long brandId) throws Exception {
        as(admin, post("/api/v1/products"), """
                {"sku": "%s", "name": "%s", "price": %s, "stockQuantity": %d, "categoryId": %d, "brandId": %d}
                """.formatted(sku, name, price, stock, categoryId, brandId))
                .andExpect(status().isCreated());
    }

    private String addToCart(String token, long productId, int quantity) throws Exception {
        return as(token, post("/api/v1/cart/items"),
                "{\"productId\": %d, \"quantity\": %d}".formatted(productId, quantity))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private long idOfProduct(String slug) throws Exception {
        String body = mockMvc.perform(get("/api/v1/products/" + slug))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private void expectStock(String slug, int stock) throws Exception {
        mockMvc.perform(get("/api/v1/products/" + slug)).andExpect(jsonPath("$.stockQuantity").value(stock));
    }

    /** Finds the id of a seeded category or brand by its slug, as a client would. */
    private long idWithSlug(MockHttpServletRequestBuilder list, String slug) throws Exception {
        String body = mockMvc.perform(list).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(body, "$[?(@.slug == '%s')].id".formatted(slug));
        return ids.getFirst().longValue();
    }

    private static String tokenOf(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private ResultActions as(String token, MockHttpServletRequestBuilder request, String json) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mockMvc.perform(request);
    }
}
