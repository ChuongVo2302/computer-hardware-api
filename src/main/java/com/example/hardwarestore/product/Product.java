package com.example.hardwarestore.product;

import com.example.hardwarestore.brand.Brand;
import com.example.hardwarestore.category.Category;
import com.example.hardwarestore.common.entity.BaseEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A product in the shop. Never deleted: "delete" sets {@code active = false} (soft delete),
 * so orders made in the past can still refer to it.
 */
@Getter
@Setter
@Entity
@Table(name = "products")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product extends BaseEntity {

    @Column(nullable = false, unique = true, length = 50)
    private String sku;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, unique = true, length = 220)
    private String slug;

    @Column(length = 5000)
    private String description;

    // BigDecimal, never double: money must not have rounding errors (0.1 + 0.2 != 0.3 with double).
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(name = "stock_quantity", nullable = false)
    private int stockQuantity;

    // LAZY: don't load the category/brand unless they are used (queries that need them fetch them explicitly).
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "brand_id", nullable = false)
    private Brand brand;

    /** Free-form technical specs, stored in a PostgreSQL JSONB column. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private Map<String, Object> specs = new LinkedHashMap<>();

    /** Image URLs in display order; the first one is the main picture. */
    @Setter(AccessLevel.NONE)
    @ElementCollection
    @CollectionTable(name = "product_images", joinColumns = @JoinColumn(name = "product_id"))
    @OrderColumn(name = "sort_order")
    @Column(name = "url", nullable = false, length = 500)
    private List<String> imageUrls = new ArrayList<>();

    @Column(nullable = false)
    private boolean active = true;

    /** Increased by Hibernate on every update; an update based on an old version fails instead of overwriting. */
    @Setter(AccessLevel.NONE)
    @Version
    @Column(nullable = false)
    private Long version;

    public Product(String sku, Category category, Brand brand) {
        this.sku = sku;
        this.category = category;
        this.brand = brand;
    }

    /** Replace the list contents (not the list itself) so Hibernate can track the change. */
    public void replaceImageUrls(List<String> urls) {
        imageUrls.clear();
        imageUrls.addAll(urls);
    }
}
