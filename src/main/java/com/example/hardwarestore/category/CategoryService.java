package com.example.hardwarestore.category;

import com.example.hardwarestore.category.dto.CategoryRequest;
import com.example.hardwarestore.category.dto.CategoryResponse;
import com.example.hardwarestore.common.exception.ConflictException;
import com.example.hardwarestore.common.exception.ResourceNotFoundException;
import com.example.hardwarestore.common.util.Slugs;
import com.example.hardwarestore.product.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;

    /** Only a handful of categories exist, so no paging. */
    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories() {
        return categoryRepository.findAll(Sort.by("name")).stream().map(CategoryResponse::from).toList();
    }

    @Transactional
    public CategoryResponse createCategory(CategoryRequest request) {
        String name = request.name().trim();
        String slug = Slugs.fromName(name);
        if (categoryRepository.existsBySlug(slug)) {
            throw new ConflictException("Category '%s' already exists".formatted(name));
        }
        return CategoryResponse.from(categoryRepository.save(new Category(name, slug, request.description())));
    }

    @Transactional
    public CategoryResponse updateCategory(Long id, CategoryRequest request) {
        Category category = findCategory(id);
        String name = request.name().trim();
        String slug = Slugs.fromName(name);
        if (categoryRepository.existsBySlugAndIdNot(slug, id)) {
            throw new ConflictException("Category '%s' already exists".formatted(name));
        }
        category.setName(name);
        category.setSlug(slug);
        category.setDescription(request.description());
        return CategoryResponse.from(category);
    }

    @Transactional
    public void deleteCategory(Long id) {
        Category category = findCategory(id);
        // Soft-deleted products still point to their category, so they block the delete too.
        if (productRepository.existsByCategoryId(id)) {
            throw new ConflictException("Category '%s' still has products and cannot be deleted"
                    .formatted(category.getName()));
        }
        categoryRepository.delete(category);
    }

    private Category findCategory(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category", "id", id));
    }
}
