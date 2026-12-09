package com.example.hardwarestore.product;

import com.example.hardwarestore.product.dto.ProductFilter;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Builds the WHERE clause of the product search from the filters the client actually sent.
 * <p>
 * A {@link Specification} is one condition; {@link Specification#allOf} joins them with AND.
 * This avoids writing one repository method per combination of filters.
 */
final class ProductSpecifications {

    private static final char LIKE_ESCAPE = '\\';
    private static final String WORD_SEPARATORS = "[\\s-]+";
    static final int MAX_SEARCH_WORDS = 5;

    private ProductSpecifications() {
    }

    static Specification<Product> matching(ProductFilter filter) {
        List<Specification<Product>> conditions = new ArrayList<>();
        conditions.add(isActive()); // the public catalog never shows soft-deleted products
        if (hasText(filter.category())) {
            conditions.add(inCategory(normalize(filter.category())));
        }
        if (hasText(filter.brand())) {
            conditions.add(ofBrand(normalize(filter.brand())));
        }
        if (filter.minPrice() != null) {
            conditions.add(priceAtLeast(filter.minPrice()));
        }
        if (filter.maxPrice() != null) {
            conditions.add(priceAtMost(filter.maxPrice()));
        }
        if (hasText(filter.q())) {
            searchWords(filter.q()).forEach(word -> conditions.add(nameOrSkuContains(word)));
        }
        return Specification.allOf(conditions);
    }

    /**
     * Splits the search text into words on spaces and hyphens, so "intel-core-i5", "core i5 14600k" and
     * "i5 intel" all find "Intel Core i5-14600K": every word must appear in the name or SKU, in any order.
     * Repeated words count once, and only the first {@value #MAX_SEARCH_WORDS} are used, which keeps the
     * WHERE clause small however long the text is.
     */
    static List<String> searchWords(String q) {
        return Arrays.stream(normalize(q).split(WORD_SEPARATORS))
                .filter(word -> !word.isEmpty())
                .distinct()
                .limit(MAX_SEARCH_WORDS)
                .toList();
    }

    private static Specification<Product> isActive() {
        return (root, query, cb) -> cb.isTrue(root.get("active"));
    }

    private static Specification<Product> inCategory(String categorySlug) {
        return (root, query, cb) -> cb.equal(root.get("category").get("slug"), categorySlug);
    }

    private static Specification<Product> ofBrand(String brandSlug) {
        return (root, query, cb) -> cb.equal(root.get("brand").get("slug"), brandSlug);
    }

    private static Specification<Product> priceAtLeast(BigDecimal min) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("price"), min);
    }

    private static Specification<Product> priceAtMost(BigDecimal max) {
        return (root, query, cb) -> cb.lessThanOrEqualTo(root.get("price"), max);
    }

    /** Case-insensitive "contains". %, _ and \ typed by the user are matched literally, not as wildcards. */
    private static Specification<Product> nameOrSkuContains(String text) {
        String pattern = "%" + escapeLike(text) + "%";
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("name")), pattern, LIKE_ESCAPE),
                cb.like(cb.lower(root.get("sku")), pattern, LIKE_ESCAPE));
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String normalize(String value) {
        return value.trim().toLowerCase(Locale.ROOT);
    }
}
