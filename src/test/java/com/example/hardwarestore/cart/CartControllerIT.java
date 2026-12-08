package com.example.hardwarestore.cart;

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

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cart endpoints over real HTTP + real PostgreSQL.
 * Every test registers a new customer (so it starts with an empty cart) and creates its own products,
 * so the stock numbers are known and not changed by other tests.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CartControllerIT {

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
            categoryId = createAsAdmin(post("/api/v1/categories"), "{\"name\": \"Cart Category %s\"}".formatted(suffix));
            brandId = createAsAdmin(post("/api/v1/brands"), "{\"name\": \"Cart Brand %s\"}".formatted(suffix));
        }
    }

    // ---------- security ----------

    @Test
    void cartWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/cart")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminCannotUseCart() throws Exception {
        mockMvc.perform(get("/api/v1/cart").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden());
    }

    // ---------- main flow ----------

    @Test
    void customerFillsChangesAndEmptiesCart() throws Exception {
        String token = registerCustomer();
        long gpuId = createProduct("100.00", 5);
        long ramId = createProduct("49.99", 10);

        // a new customer has an empty cart
        as(token, get("/api/v1/cart"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.subtotal").value(0));

        // adding the same product twice merges into one line
        addItem(token, gpuId, 1).andExpect(status().isOk());
        String body = addItem(token, gpuId, 2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].quantity").value(3))
                .andExpect(jsonPath("$.items[0].lineTotal").value(300.00))
                .andReturn().getResponse().getContentAsString();
        long gpuItemId = ((Number) JsonPath.read(body, "$.items[0].id")).longValue();

        addItem(token, ramId, 2)
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalQuantity").value(5))
                .andExpect(jsonPath("$.subtotal").value(399.98));

        // change the quantity; more than the stock is refused
        as(token, patch("/api/v1/cart/items/" + gpuItemId), "{\"quantity\": 5}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantity").value(5));
        as(token, patch("/api/v1/cart/items/" + gpuItemId), "{\"quantity\": 6}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(startsWith("Only 5 of")));

        // remove one item, then empty the cart
        as(token, delete("/api/v1/cart/items/" + gpuItemId), null).andExpect(status().isNoContent());
        as(token, get("/api/v1/cart"), null)
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].productId").value(ramId));
        as(token, delete("/api/v1/cart"), null).andExpect(status().isNoContent());
        as(token, get("/api/v1/cart"), null).andExpect(jsonPath("$.items.length()").value(0));
    }

    // ---------- rules ----------

    @Test
    void invalidAddRequestsAreRejected() throws Exception {
        String token = registerCustomer();
        long productId = createProduct("10.00", 50);

        as(token, post("/api/v1/cart/items"), "{\"productId\": %d, \"quantity\": 0}".formatted(productId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.quantity").exists());
        addItem(token, 999_999_999L, 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product with id 999999999 does not exist"));
        // per-product limit also applies to the merged quantity
        addItem(token, productId, 10).andExpect(status().isOk());
        addItem(token, productId, 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("You can have at most 10 of one product in the cart"));
    }

    @Test
    void customerCannotTouchAnotherCustomersItem() throws Exception {
        String alice = registerCustomer();
        String bob = registerCustomer();
        String body = addItem(alice, createProduct("10.00", 5), 1)
                .andReturn().getResponse().getContentAsString();
        long aliceItemId = ((Number) JsonPath.read(body, "$.items[0].id")).longValue();

        as(bob, patch("/api/v1/cart/items/" + aliceItemId), "{\"quantity\": 2}")
                .andExpect(status().isNotFound());
        as(bob, delete("/api/v1/cart/items/" + aliceItemId), null)
                .andExpect(status().isNotFound());
        as(alice, get("/api/v1/cart"), null)
                .andExpect(jsonPath("$.items[0].quantity").value(1));
    }

    @Test
    void productRemovedFromCatalogStaysInCartAsUnavailable() throws Exception {
        String token = registerCustomer();
        long productId = createProduct("10.00", 5);
        addItem(token, productId, 2).andExpect(jsonPath("$.items[0].available").value(true));

        as(adminToken, delete("/api/v1/products/" + productId), null).andExpect(status().isNoContent());

        as(token, get("/api/v1/cart"), null)
                .andExpect(jsonPath("$.items[0].productId").value(productId))
                .andExpect(jsonPath("$.items[0].available").value(false));
        addItem(token, productId, 1).andExpect(status().isBadRequest());
    }

    // ---------- helpers ----------

    private ResultActions addItem(String token, long productId, int quantity) throws Exception {
        return as(token, post("/api/v1/cart/items"),
                "{\"productId\": %d, \"quantity\": %d}".formatted(productId, quantity));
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
                                {"email": "cart-%s@example.com", "password": "secret123", "fullName": "Shopper"}
                                """.formatted(randomSuffix())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private long createProduct(String price, int stock) throws Exception {
        String suffix = randomSuffix();
        return createAsAdmin(post("/api/v1/products"), """
                {"sku": "CART-%1$s", "name": "Cart Part %1$s", "price": %2$s, "stockQuantity": %3$d,
                 "categoryId": %4$d, "brandId": %5$d}
                """.formatted(suffix, price, stock, categoryId, brandId));
    }

    private long createAsAdmin(MockHttpServletRequestBuilder request, String json) throws Exception {
        String body = as(adminToken, request, json)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private static String randomSuffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
