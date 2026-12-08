package com.example.hardwarestore.brand;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BrandRepository extends JpaRepository<Brand, Long> {

    boolean existsBySlug(String slug);

    /** Used on update: is the slug taken by a <em>different</em> brand? */
    boolean existsBySlugAndIdNot(String slug, Long id);
}
