package com.example.hardwarestore.category;

import com.example.hardwarestore.category.dto.CategoryRequest;
import com.example.hardwarestore.category.dto.CategoryResponse;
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
class CategoryServiceTest {

    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private CategoryService categoryService;

    @Test
    void create_generatesSlugFromTrimmedName() {
        when(categoryRepository.existsBySlug("graphics-card")).thenReturn(false);
        when(categoryRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        CategoryResponse response = categoryService.createCategory(new CategoryRequest("  Graphics Card ", "GPUs"));

        ArgumentCaptor<Category> saved = ArgumentCaptor.forClass(Category.class);
        verify(categoryRepository).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Graphics Card");
        assertThat(response.slug()).isEqualTo("graphics-card");
    }

    @Test
    void create_nameWithExistingSlug_throwsConflict() {
        when(categoryRepository.existsBySlug("cpu")).thenReturn(true);

        assertThatThrownBy(() -> categoryService.createCategory(new CategoryRequest("cpu", null)))
                .isInstanceOf(ConflictException.class);
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void update_toNameOfAnotherCategory_throwsConflict() {
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(new Category("CPU", "cpu", null)));
        when(categoryRepository.existsBySlugAndIdNot("gpu", 1L)).thenReturn(true);

        assertThatThrownBy(() -> categoryService.updateCategory(1L, new CategoryRequest("GPU", null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void delete_categoryWithProducts_throwsConflict() {
        Category category = new Category("CPU", "cpu", null);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(productRepository.existsByCategoryId(1L)).thenReturn(true);

        assertThatThrownBy(() -> categoryService.deleteCategory(1L))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("still has products");
        verify(categoryRepository, never()).delete(any());
    }

    @Test
    void delete_emptyCategory_deletesIt() {
        Category category = new Category("CPU", "cpu", null);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(productRepository.existsByCategoryId(1L)).thenReturn(false);

        categoryService.deleteCategory(1L);

        verify(categoryRepository).delete(category);
    }

    @Test
    void delete_unknownCategory_throwsNotFound() {
        when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> categoryService.deleteCategory(99L)).isInstanceOf(ResourceNotFoundException.class);
    }
}
