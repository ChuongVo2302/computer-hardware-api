package com.example.hardwarestore.brand;

import com.example.hardwarestore.brand.dto.BrandRequest;
import com.example.hardwarestore.brand.dto.BrandResponse;
import com.example.hardwarestore.common.exception.ConflictException;
import com.example.hardwarestore.common.exception.ResourceNotFoundException;
import com.example.hardwarestore.product.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BrandServiceTest {

    @Mock
    private BrandRepository brandRepository;
    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private BrandService brandService;

    @Test
    void create_generatesSlugFromTrimmedName() {
        when(brandRepository.existsBySlug("western-digital")).thenReturn(false);
        when(brandRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        BrandResponse response = brandService.createBrand(new BrandRequest("  Western Digital "));

        ArgumentCaptor<Brand> saved = ArgumentCaptor.forClass(Brand.class);
        verify(brandRepository).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Western Digital");
        assertThat(response.slug()).isEqualTo("western-digital");
    }

    @Test
    void create_nameWithExistingSlug_throwsConflict() {
        // "g.skill" and "G Skill" both become "g-skill"
        when(brandRepository.existsBySlug("g-skill")).thenReturn(true);

        assertThatThrownBy(() -> brandService.createBrand(new BrandRequest("G Skill")))
                .isInstanceOf(ConflictException.class);
        verify(brandRepository, never()).save(any());
    }

    @Test
    void update_renamesBrandAndRegeneratesSlug() {
        Brand brand = new Brand("Asus", "asus");
        when(brandRepository.findById(1L)).thenReturn(Optional.of(brand));
        when(brandRepository.existsBySlugAndIdNot("asus-rog", 1L)).thenReturn(false);

        BrandResponse response = brandService.updateBrand(1L, new BrandRequest("ASUS ROG"));

        assertThat(brand.getName()).isEqualTo("ASUS ROG");
        assertThat(response.slug()).isEqualTo("asus-rog");
    }

    @Test
    void update_toNameOfAnotherBrand_throwsConflict() {
        Brand brand = new Brand("Intel", "intel");
        when(brandRepository.findById(1L)).thenReturn(Optional.of(brand));
        when(brandRepository.existsBySlugAndIdNot("amd", 1L)).thenReturn(true);

        assertThatThrownBy(() -> brandService.updateBrand(1L, new BrandRequest("AMD")))
                .isInstanceOf(ConflictException.class);
        assertThat(brand.getName()).isEqualTo("Intel");
    }

    @Test
    void delete_brandWithProducts_throwsConflict() {
        when(brandRepository.findById(1L)).thenReturn(Optional.of(new Brand("Intel", "intel")));
        when(productRepository.existsByBrandId(1L)).thenReturn(true);

        assertThatThrownBy(() -> brandService.deleteBrand(1L))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("still has products");
        verify(brandRepository, never()).delete(any());
    }

    @Test
    void delete_brandWithoutProducts_deletesIt() {
        Brand brand = new Brand("Intel", "intel");
        when(brandRepository.findById(1L)).thenReturn(Optional.of(brand));
        when(productRepository.existsByBrandId(1L)).thenReturn(false);

        brandService.deleteBrand(1L);

        verify(brandRepository).delete(brand);
    }

    @Test
    void update_unknownBrand_throwsNotFound() {
        when(brandRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> brandService.updateBrand(99L, new BrandRequest("Anything")))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
