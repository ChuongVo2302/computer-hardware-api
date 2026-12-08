package com.example.hardwarestore.product;

import com.example.hardwarestore.common.dto.PageResponse;
import com.example.hardwarestore.product.dto.ProductFilter;
import com.example.hardwarestore.product.dto.ProductRequest;
import com.example.hardwarestore.product.dto.ProductResponse;
import com.example.hardwarestore.product.dto.ProductSummaryResponse;
import com.example.hardwarestore.product.dto.UpdateStockRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET is public; POST/PUT/PATCH/DELETE are ADMIN-only (see SecurityConfig).
 * Public reads use the slug (nice URLs), admin writes use the id (the slug changes when the name changes).
 */
@Tag(name = "Products")
@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    @Operation(summary = "Search products",
            description = "All filters are optional. Sort by name, price or createdAt, e.g. sort=price,asc")
    @SecurityRequirements
    @GetMapping
    public PageResponse<ProductSummaryResponse> searchProducts(
            @Valid @ParameterObject ProductFilter filter,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return productService.searchProducts(filter, pageable);
    }

    @Operation(summary = "Get product details")
    @SecurityRequirements
    @GetMapping("/{slug}")
    public ProductResponse getProduct(@PathVariable String slug) {
        return productService.getProductBySlug(slug);
    }

    @Operation(summary = "Create a product (ADMIN)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse createProduct(@Valid @RequestBody ProductRequest request) {
        return productService.createProduct(request);
    }

    @Operation(summary = "Update a product (ADMIN)")
    @PutMapping("/{id}")
    public ProductResponse updateProduct(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        return productService.updateProduct(id, request);
    }

    @Operation(summary = "Set the stock quantity (ADMIN)")
    @PatchMapping("/{id}/stock")
    public ProductResponse updateStock(@PathVariable Long id, @Valid @RequestBody UpdateStockRequest request) {
        return productService.updateStock(id, request.stockQuantity());
    }

    @Operation(summary = "Hide a product from the catalog (ADMIN, soft delete)")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProduct(@PathVariable Long id) {
        productService.deleteProduct(id);
    }
}
