package com.example.hardwarestore;

import com.jayway.jsonpath.JsonPath;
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

import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole shopping journey in one story, over real HTTP + real PostgreSQL, the way a client app would call the API:
 * <ol>
 *   <li>the admin puts two new parts on sale (in the seeded GPU and CPU categories)</li>
 *   <li>a customer registers, logs in, finds the parts and fills a cart</li>
 *   <li>the customer refreshes the access token, then logs out</li>
 * </ol>
 * Feature-level edge cases live in the per-feature ITs; this test proves the pieces fit together.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class BuyingJourneyIT {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void customerFindsPartsAndFillsTheCart() throws Exception {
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

        // the cart only checks stock, it does not take it
        expectStock(gpuSlug, 10);
        expectStock("journey-ryzen-chip-" + run, 5);

        // ---------- 5. the access token is short-lived: the app swaps the refresh token for a new pair ----------
        String refreshed = mockMvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\": \"%s\"}".formatted(refreshToken)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        customer = JsonPath.read(refreshed, "$.accessToken");
        refreshToken = JsonPath.read(refreshed, "$.refreshToken");

        as(customer, get("/api/v1/cart"), null).andExpect(jsonPath("$.totalQuantity").value(4));

        // ---------- 6. the customer logs out; the refresh token stops working ----------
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
