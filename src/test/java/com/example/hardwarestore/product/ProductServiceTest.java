package com.example.hardwarestore.product;

import com.example.hardwarestore.brand.Brand;
import com.example.hardwarestore.brand.BrandRepository;
import com.example.hardwarestore.category.Category;
import com.example.hardwarestore.category.CategoryRepository;
import com.example.hardwarestore.common.exception.BadRequestException;
import com.example.hardwarestore.common.exception.ConflictException;
import com.example.hardwarestore.common.exception.ResourceNotFoundException;
import com.example.hardwarestore.product.dto.ProductFilter;
import com.example.hardwarestore.product.dto.ProductRequest;
import com.example.hardwarestore.product.dto.ProductResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    private static final Category CPU = new Category("CPU", "cpu", null);
    private static final Brand AMD = new Brand("AMD", "amd");

    @Mock
    private ProductRepository productRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private BrandRepository brandRepository;

    @InjectMocks
    private ProductService productService;

    // ---------- create ----------

    @Test
    void create_validRequest_savesProductWithNormalizedSkuAndGeneratedSlug() {
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(CPU));
        when(brandRepository.findById(2L)).thenReturn(Optional.of(AMD));
        when(productRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ProductResponse response = productService.createProduct(request(" amd-r5-7600 ", " AMD Ryzen 5 7600 "));

        ArgumentCaptor<Product> saved = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(saved.capture());
        Product product = saved.getValue();
        assertThat(product.getSku()).isEqualTo("AMD-R5-7600");
        assertThat(product.getName()).isEqualTo("AMD Ryzen 5 7600");
        assertThat(product.getSlug()).isEqualTo("amd-ryzen-5-7600");
        assertThat(product.getCategory()).isSameAs(CPU);
        assertThat(product.getBrand()).isSameAs(AMD);
        assertThat(product.getSpecs()).containsEntry("socket", "AM5");
        assertThat(product.getImageUrls()).containsExactly("https://img.example.com/r5.png");
        assertThat(product.isActive()).isTrue();
        assertThat(response.category().slug()).isEqualTo("cpu");
    }

    @Test
    void create_duplicateSku_throwsConflict() {
        when(productRepository.existsBySku("AMD-R5-7600")).thenReturn(true);

        assertThatThrownBy(() -> productService.createProduct(request("amd-r5-7600", "AMD Ryzen 5 7600")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("AMD-R5-7600");
        verify(productRepository, never()).save(any());
    }

    @Test
    void create_unknownCategory_throwsBadRequest() {
        when(categoryRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.createProduct(request("SKU-1", "Some CPU")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Category with id 1 does not exist");
        verify(productRepository, never()).save(any());
    }

    // ---------- update / stock / delete ----------

    @Test
    void update_skuUsedByAnotherProduct_throwsConflict() {
        when(productRepository.findById(5L)).thenReturn(Optional.of(product()));
        when(productRepository.existsBySkuAndIdNot("TAKEN", 5L)).thenReturn(true);

        assertThatThrownBy(() -> productService.updateProduct(5L, request("taken", "New name")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void update_unknownProduct_throwsNotFound() {
        when(productRepository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.updateProduct(5L, request("SKU-1", "Name")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateStock_setsExactQuantity() {
        Product product = product();
        when(productRepository.findById(5L)).thenReturn(Optional.of(product));

        productService.updateStock(5L, 42);

        assertThat(product.getStockQuantity()).isEqualTo(42);
    }

    @Test
    void delete_hidesProductInsteadOfRemovingIt() {
        Product product = product();
        when(productRepository.findById(5L)).thenReturn(Optional.of(product));

        productService.deleteProduct(5L);

        assertThat(product.isActive()).isFalse();
        verify(productRepository, never()).delete(any(Product.class));
    }

    // ---------- read ----------

    @Test
    void getBySlug_missingOrInactive_throwsNotFound() {
        when(productRepository.findBySlugAndActiveTrue(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getProductBySlug("old-product"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Product not found with slug 'old-product'");
    }

    @Test
    void search_minPriceAboveMaxPrice_throwsBadRequest() {
        ProductFilter filter = new ProductFilter(null, null, new BigDecimal("500"), new BigDecimal("100"), null);

        assertThatThrownBy(() -> productService.searchProducts(filter, PageRequest.of(0, 20)))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(productRepository);
    }

    @Test
    void search_sortByFieldNotAllowed_throwsBadRequest() {
        Pageable pageable = PageRequest.of(0, 20, Sort.by("version"));

        assertThatThrownBy(() -> productService.searchProducts(emptyFilter(), pageable))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("'version'");
    }

    @Test
    @SuppressWarnings("unchecked")
    void search_addsIdAsLastSortKeySoPagingIsStable() {
        when(productRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());

        productService.searchProducts(emptyFilter(), PageRequest.of(2, 10, Sort.by(Sort.Direction.ASC, "price")));

        ArgumentCaptor<Pageable> used = ArgumentCaptor.forClass(Pageable.class);
        verify(productRepository).findAll(any(Specification.class), used.capture());
        assertThat(used.getValue().getPageNumber()).isEqualTo(2);
        assertThat(used.getValue().getSort()).containsExactly(Sort.Order.asc("price"), Sort.Order.asc("id"));
    }

    // ---------- helpers ----------

    private static ProductRequest request(String sku, String name) {
        return new ProductRequest(sku, name, "desc", new BigDecimal("199.99"), 10, 1L, 2L,
                Map.of("socket", "AM5"), List.of("https://img.example.com/r5.png"));
    }

    private static ProductFilter emptyFilter() {
        return new ProductFilter(null, null, null, null, null);
    }

    private static Product product() {
        Product product = new Product("OLD-SKU", CPU, AMD);
        product.setName("Old name");
        product.setSlug("old-name");
        product.setPrice(new BigDecimal("100.00"));
        product.setStockQuantity(3);
        return product;
    }
}
