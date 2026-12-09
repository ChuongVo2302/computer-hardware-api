package com.example.hardwarestore.product;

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

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Catalog endpoints (categories, brands, products) over real HTTP + real PostgreSQL.
 * <p>
 * The database is shared by all integration tests, so every test creates its own category and brand
 * with random names and filters by them. That way other tests' products never change the expected results.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ProductControllerIT {

    private static String adminToken; // logging in hashes a password (slow), so do it once for the class

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void loginAdminOnce() throws Exception {
        if (adminToken == null) {
            String body = mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"email": "admin@hardwarestore.local", "password": "Admin@12345"}
                                    """))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            adminToken = JsonPath.read(body, "$.accessToken");
        }
    }

    // ---------- public reads (seed data from V6) ----------

    @Test
    void catalogCanBeReadWithoutToken() throws Exception {
        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].slug", hasItem("gpu")));
        mockMvc.perform(get("/api/v1/brands"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].slug", hasItem("g-skill")));
        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(14)))
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    void getSeededProductBySlugReturnsSpecsFromJsonb() throws Exception {
        mockMvc.perform(get("/api/v1/products/amd-ryzen-7-7800x3d"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("AMD-R7-7800X3D"))
                .andExpect(jsonPath("$.category.slug").value("cpu"))
                .andExpect(jsonPath("$.brand.name").value("AMD"))
                .andExpect(jsonPath("$.specs.socket").value("AM5"))
                .andExpect(jsonPath("$.specs.cores").value(8))
                .andExpect(jsonPath("$.version").doesNotExist());
    }

    @Test
    void unknownSlugReturns404() throws Exception {
        mockMvc.perform(get("/api/v1/products/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Product not found with slug 'does-not-exist'"));
    }

    // ---------- search ----------

    @Test
    void searchFiltersByCategoryBrandPriceAndText() throws Exception {
        String suffix = randomSuffix();
        long categoryId = createCategory("IT Category " + suffix);
        long brandId = createBrand("IT Brand " + suffix);
        long otherBrandId = createBrand("IT Other " + suffix);
        String cheap = "CHEAP-" + suffix.toUpperCase(); // SKUs are stored in upper case
        String mid = "MID-" + suffix.toUpperCase();
        String pricey = "PRICEY-" + suffix.toUpperCase();
        createProduct(cheap, "Cheap Part " + suffix, "100.00", categoryId, brandId);
        createProduct(mid, "Middle Part " + suffix, "200.00", categoryId, brandId);
        createProduct(pricey, "Pricey Part " + suffix, "300.00", categoryId, otherBrandId);
        String category = "it-category-" + suffix;

        // category only
        search("category=" + category)
                .andExpect(jsonPath("$.totalElements").value(3));
        // + brand
        search("category=" + category + "&brand=it-brand-" + suffix)
                .andExpect(jsonPath("$.content[*].sku", containsInAnyOrder(cheap, mid)));
        // + price range (inclusive)
        search("category=" + category + "&minPrice=150&maxPrice=300")
                .andExpect(jsonPath("$.content[*].sku", containsInAnyOrder(mid, pricey)));
        // text search in name, case-insensitive
        search("category=" + category + "&q=MIDDLE")
                .andExpect(jsonPath("$.content[*].sku", contains(mid)));
        // sorting
        search("category=" + category + "&sort=price,desc")
                .andExpect(jsonPath("$.content[*].sku", contains(pricey, mid, cheap)));
    }

    @Test
    void textSearchMatchesEveryWordInAnyOrder() throws Exception {
        String suffix = randomSuffix();
        long categoryId = createCategory("IT Category " + suffix);
        long brandId = createBrand("IT Brand " + suffix);
        String i5 = "I5-" + suffix.toUpperCase();
        String i7 = "BOXED-" + suffix.toUpperCase(); // "boxed" is only in the SKU, not the name
        createProduct(i5, "Acme Core i5-14600K " + suffix, "300.00", categoryId, brandId);
        createProduct(i7, "Acme Core i7-14700K " + suffix, "400.00", categoryId, brandId);
        String category = "category=it-category-" + suffix + "&q=";

        // hyphens split words like spaces, so a slug-like query works
        search(category + "acme-core-i5").andExpect(jsonPath("$.content[*].sku", contains(i5)));
        // the words don't have to be next to each other in the name
        search(category + "core i5 14600k").andExpect(jsonPath("$.content[*].sku", contains(i5)));
        // any order, any case
        search(category + "14600K ACME").andExpect(jsonPath("$.content[*].sku", contains(i5)));
        // a word can match the SKU while another matches the name
        search(category + "boxed acme").andExpect(jsonPath("$.content[*].sku", contains(i7)));
        // one word matching both
        search(category + "core").andExpect(jsonPath("$.content[*].sku", containsInAnyOrder(i5, i7)));
        // every word must match
        search(category + "core i9").andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void searchWithNotAllowedSortFieldReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/products").param("sort", "version,asc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void searchWithInvalidPriceReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/products").param("minPrice", "abc"))
                .andExpect(status().isBadRequest());
    }

    // ---------- security on writes ----------

    @Test
    void writingWithoutTokenReturns401() throws Exception {
        mockMvc.perform(post("/api/v1/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Hacked\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerCannotChangeTheCatalog() throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "shopper-%s@example.com", "password": "secret123", "fullName": "Shopper"}
                                """.formatted(randomSuffix())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String customerToken = JsonPath.read(body, "$.accessToken");

        mockMvc.perform(post("/api/v1/categories")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Hacked\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/products/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden());
    }

    // ---------- admin product management ----------

    @Test
    void adminCreatesProductWithSpecsAndImages() throws Exception {
        String suffix = randomSuffix();
        long categoryId = createCategory("IT Category " + suffix);
        long brandId = createBrand("IT Brand " + suffix);

        asAdmin(post("/api/v1/products"), """
                {"sku": "new-%1$s", "name": "New GPU %1$s", "price": 499.90, "stockQuantity": 7,
                 "categoryId": %2$d, "brandId": %3$d,
                 "specs": {"memoryGB": 16, "memoryType": "GDDR6", "rgb": null},
                 "imageUrls": ["https://img.example.com/1.png", "https://img.example.com/2.png"]}
                """.formatted(suffix, categoryId, brandId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("NEW-" + suffix.toUpperCase()))
                .andExpect(jsonPath("$.slug").value("new-gpu-" + suffix))
                .andExpect(jsonPath("$.specs.memoryGB").value(16))
                .andExpect(jsonPath("$.imageUrls[1]").value("https://img.example.com/2.png"));

        mockMvc.perform(get("/api/v1/products/new-gpu-" + suffix))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.specs.memoryType").value("GDDR6"))
                .andExpect(jsonPath("$.imageUrls.length()").value(2));
        search("category=it-category-" + suffix)
                .andExpect(jsonPath("$.content[0].thumbnailUrl").value("https://img.example.com/1.png"));
    }

    @Test
    void createProductWithInvalidBodyReturns400WithFieldErrors() throws Exception {
        asAdmin(post("/api/v1/products"), """
                {"sku": "", "name": "X", "price": -5, "stockQuantity": -1, "imageUrls": ["not a url"]}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.sku").exists())
                .andExpect(jsonPath("$.fieldErrors.price").exists())
                .andExpect(jsonPath("$.fieldErrors.stockQuantity").exists())
                .andExpect(jsonPath("$.fieldErrors.categoryId").exists());
    }

    @Test
    void createProductWithDuplicateSkuReturns409() throws Exception {
        String suffix = randomSuffix();
        long categoryId = createCategory("IT Category " + suffix);
        long brandId = createBrand("IT Brand " + suffix);
        createProduct("DUP-" + suffix, "First " + suffix, "10.00", categoryId, brandId);

        asAdmin(post("/api/v1/products"), productJson("dup-" + suffix, "Second " + suffix, "10.00", categoryId, brandId))
                .andExpect(status().isConflict());
    }

    @Test
    void adminUpdatesProductAndStock() throws Exception {
        String suffix = randomSuffix();
        long categoryId = createCategory("IT Category " + suffix);
        long brandId = createBrand("IT Brand " + suffix);
        long id = createProduct("UPD-" + suffix, "Before " + suffix, "10.00", categoryId, brandId);

        asAdmin(put("/api/v1/products/" + id), productJson("UPD-" + suffix, "After " + suffix, "12.50", categoryId, brandId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("after-" + suffix));
        asAdmin(patch("/api/v1/products/" + id + "/stock"), "{\"stockQuantity\": 99}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockQuantity").value(99));

        mockMvc.perform(get("/api/v1/products/after-" + suffix))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockQuantity").value(99));
        mockMvc.perform(get("/api/v1/products/before-" + suffix)).andExpect(status().isNotFound());
    }

    @Test
    void deletedProductDisappearsFromCatalog() throws Exception {
        String suffix = randomSuffix();
        long categoryId = createCategory("IT Category " + suffix);
        long brandId = createBrand("IT Brand " + suffix);
        long id = createProduct("DEL-" + suffix, "Doomed " + suffix, "10.00", categoryId, brandId);

        asAdmin(delete("/api/v1/products/" + id), null).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/products/doomed-" + suffix)).andExpect(status().isNotFound());
        search("category=it-category-" + suffix).andExpect(jsonPath("$.totalElements").value(0));
    }

    // ---------- admin category / brand management ----------

    @Test
    void categoryWithProductsCannotBeDeletedButEmptyOneCan() throws Exception {
        String suffix = randomSuffix();
        long usedCategoryId = createCategory("IT Used " + suffix);
        long emptyCategoryId = createCategory("IT Empty " + suffix);
        long brandId = createBrand("IT Brand " + suffix);
        long productId = createProduct("CAT-" + suffix, "Part " + suffix, "10.00", usedCategoryId, brandId);
        // Even a soft-deleted product keeps its category in use.
        asAdmin(delete("/api/v1/products/" + productId), null).andExpect(status().isNoContent());

        asAdmin(delete("/api/v1/categories/" + usedCategoryId), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Category 'IT Used %s' still has products and cannot be deleted"
                        .formatted(suffix)));
        asAdmin(delete("/api/v1/categories/" + emptyCategoryId), null)
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(jsonPath("$[*].slug", not(hasItem("it-empty-" + suffix))));
    }

    @Test
    void duplicateCategoryNameReturns409() throws Exception {
        asAdmin(post("/api/v1/categories"), "{\"name\": \"  gpu \"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Category 'gpu' already exists"));
    }

    @Test
    void adminRenamesBrand() throws Exception {
        String suffix = randomSuffix();
        long brandId = createBrand("IT Old " + suffix);

        asAdmin(put("/api/v1/brands/" + brandId), "{\"name\": \"IT New %s\"}".formatted(suffix))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("it-new-" + suffix));
    }

    // ---------- helpers ----------

    private ResultActions search(String query) throws Exception {
        return mockMvc.perform(get("/api/v1/products?" + query)).andExpect(status().isOk());
    }

    private ResultActions asAdmin(MockHttpServletRequestBuilder request, String json) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken);
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mockMvc.perform(request);
    }

    private long createCategory(String name) throws Exception {
        return createAndGetId(post("/api/v1/categories"), "{\"name\": \"%s\"}".formatted(name));
    }

    private long createBrand(String name) throws Exception {
        return createAndGetId(post("/api/v1/brands"), "{\"name\": \"%s\"}".formatted(name));
    }

    private long createProduct(String sku, String name, String price, long categoryId, long brandId) throws Exception {
        return createAndGetId(post("/api/v1/products"), productJson(sku, name, price, categoryId, brandId));
    }

    private long createAndGetId(MockHttpServletRequestBuilder request, String json) throws Exception {
        String body = asAdmin(request, json)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private static String productJson(String sku, String name, String price, long categoryId, long brandId) {
        return """
                {"sku": "%s", "name": "%s", "price": %s, "stockQuantity": 5, "categoryId": %d, "brandId": %d}
                """.formatted(sku, name, price, categoryId, brandId);
    }

    private static String randomSuffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
