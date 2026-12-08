package com.example.hardwarestore.brand;

import com.example.hardwarestore.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A manufacturer such as Intel, AMD or ASUS. The slug ("asus") is used in product filters. */
@Getter
@Setter
@Entity
@Table(name = "brands")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Brand extends BaseEntity {

    @Column(nullable = false, unique = true, length = 50)
    private String name;

    @Column(nullable = false, unique = true, length = 60)
    private String slug;

    public Brand(String name, String slug) {
        this.name = name;
        this.slug = slug;
    }
}
