package com.example.hardwarestore.brand;

import com.example.hardwarestore.brand.dto.BrandRequest;
import com.example.hardwarestore.brand.dto.BrandResponse;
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
public class BrandService {

    private final BrandRepository brandRepository;
    private final ProductRepository productRepository;

    @Transactional(readOnly = true)
    public List<BrandResponse> listBrands() {
        return brandRepository.findAll(Sort.by("name")).stream().map(BrandResponse::from).toList();
    }

    @Transactional
    public BrandResponse createBrand(BrandRequest request) {
        String name = request.name().trim();
        String slug = Slugs.fromName(name);
        if (brandRepository.existsBySlug(slug)) {
            throw new ConflictException("Brand '%s' already exists".formatted(name));
        }
        return BrandResponse.from(brandRepository.save(new Brand(name, slug)));
    }

    @Transactional
    public BrandResponse updateBrand(Long id, BrandRequest request) {
        Brand brand = findBrand(id);
        String name = request.name().trim();
        String slug = Slugs.fromName(name);
        if (brandRepository.existsBySlugAndIdNot(slug, id)) {
            throw new ConflictException("Brand '%s' already exists".formatted(name));
        }
        brand.setName(name);
        brand.setSlug(slug);
        return BrandResponse.from(brand);
    }

    @Transactional
    public void deleteBrand(Long id) {
        Brand brand = findBrand(id);
        // Soft-deleted products still point to their brand, so they block the delete too.
        if (productRepository.existsByBrandId(id)) {
            throw new ConflictException("Brand '%s' still has products and cannot be deleted".formatted(brand.getName()));
        }
        brandRepository.delete(brand);
    }

    private Brand findBrand(Long id) {
        return brandRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Brand", "id", id));
    }
}
