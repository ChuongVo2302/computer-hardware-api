package com.example.hardwarestore.product;

import com.example.hardwarestore.brand.Brand;
import com.example.hardwarestore.brand.BrandRepository;
import com.example.hardwarestore.category.Category;
import com.example.hardwarestore.category.CategoryRepository;
import com.example.hardwarestore.common.dto.PageResponse;
import com.example.hardwarestore.common.exception.BadRequestException;
import com.example.hardwarestore.common.exception.ConflictException;
import com.example.hardwarestore.common.exception.ResourceNotFoundException;
import com.example.hardwarestore.common.util.Slugs;
import com.example.hardwarestore.product.dto.ProductFilter;
import com.example.hardwarestore.product.dto.ProductRequest;
import com.example.hardwarestore.product.dto.ProductResponse;
import com.example.hardwarestore.product.dto.ProductSummaryResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ProductService {

    /** Clients may only sort by these fields (not by e.g. "version" or a field that does not exist). */
    static final Set<String> SORTABLE_FIELDS = Set.of("name", "price", "createdAt");

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;

    // ---------- public catalog ----------

    @Transactional(readOnly = true)
    public PageResponse<ProductSummaryResponse> searchProducts(ProductFilter filter, Pageable pageable) {
        if (filter.minPrice() != null && filter.maxPrice() != null
                && filter.minPrice().compareTo(filter.maxPrice()) > 0) {
            throw new BadRequestException("minPrice must not be greater than maxPrice");
        }
        for (Sort.Order order : pageable.getSort()) {
            if (!SORTABLE_FIELDS.contains(order.getProperty())) {
                throw new BadRequestException("Cannot sort by '%s'. Allowed: createdAt, name, price"
                        .formatted(order.getProperty()));
            }
        }
        // id as the last sort key: products with the same price/name always come in the same order,
        // so a product never shows up on two pages (or on none).
        Pageable stableOrder = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                pageable.getSort().and(Sort.by("id")));

        return PageResponse.from(productRepository
                .findAll(ProductSpecifications.matching(filter), stableOrder)
                .map(ProductSummaryResponse::from));
    }

    @Transactional(readOnly = true)
    public ProductResponse getProductBySlug(String slug) {
        return productRepository.findBySlugAndActiveTrue(slug)
                .map(ProductResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "slug", slug));
    }

    // ---------- admin ----------

    @Transactional
    public ProductResponse createProduct(ProductRequest request) {
        String sku = normalizeSku(request.sku());
        String slug = Slugs.fromName(request.name().trim());
        if (productRepository.existsBySku(sku)) {
            throw new ConflictException("SKU '%s' is already used by another product".formatted(sku));
        }
        if (productRepository.existsBySlug(slug)) {
            throw new ConflictException("A product with the same name already exists");
        }

        Product product = new Product(sku, findCategory(request.categoryId()), findBrand(request.brandId()));
        applyDetails(product, request, slug);
        return ProductResponse.from(productRepository.save(product));
    }

    @Transactional
    public ProductResponse updateProduct(Long id, ProductRequest request) {
        Product product = findProduct(id);
        String sku = normalizeSku(request.sku());
        String slug = Slugs.fromName(request.name().trim());
        if (productRepository.existsBySkuAndIdNot(sku, id)) {
            throw new ConflictException("SKU '%s' is already used by another product".formatted(sku));
        }
        if (productRepository.existsBySlugAndIdNot(slug, id)) {
            throw new ConflictException("A product with the same name already exists");
        }

        product.setSku(sku);
        product.setCategory(findCategory(request.categoryId()));
        product.setBrand(findBrand(request.brandId()));
        applyDetails(product, request, slug);
        return ProductResponse.from(product);
    }

    @Transactional
    public ProductResponse updateStock(Long id, int stockQuantity) {
        Product product = findProduct(id);
        product.setStockQuantity(stockQuantity);
        return ProductResponse.from(product);
    }

    /** Soft delete: the product disappears from the catalog but stays in the database for past orders. */
    @Transactional
    public void deleteProduct(Long id) {
        findProduct(id).setActive(false);
    }

    // ---------- helpers ----------

    private void applyDetails(Product product, ProductRequest request, String slug) {
        product.setName(request.name().trim());
        product.setSlug(slug);
        product.setDescription(request.description());
        product.setPrice(request.price());
        product.setStockQuantity(request.stockQuantity());
        product.setSpecs(request.specs() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(request.specs()));
        product.replaceImageUrls(request.imageUrls() == null ? List.of() : request.imageUrls());
    }

    private static String normalizeSku(String sku) {
        return sku.trim().toUpperCase(Locale.ROOT);
    }

    private Product findProduct(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
    }

    // 400, not 404: the URL was found, but the body points to something that doesn't exist.
    private Category findCategory(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new BadRequestException("Category with id %d does not exist".formatted(id)));
    }

    private Brand findBrand(Long id) {
        return brandRepository.findById(id)
                .orElseThrow(() -> new BadRequestException("Brand with id %d does not exist".formatted(id)));
    }
}
