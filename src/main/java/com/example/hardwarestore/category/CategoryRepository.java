package com.example.hardwarestore.category;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    boolean existsBySlug(String slug);

    /** Used on update: is the slug taken by a <em>different</em> category? */
    boolean existsBySlugAndIdNot(String slug, Long id);
}
