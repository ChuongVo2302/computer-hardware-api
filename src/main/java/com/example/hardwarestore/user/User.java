package com.example.hardwarestore.user;

import com.example.hardwarestore.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A registered account. The password is never stored, only its BCrypt hash.
 */
@Getter
@Setter
@Entity
@Table(name = "users") // "user" is a reserved word in PostgreSQL
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA needs a no-arg constructor
public class User extends BaseEntity {

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(length = 20)
    private String phone;

    @Enumerated(EnumType.STRING) // store "ADMIN", not 1: safe if the enum order changes
    @Column(nullable = false, length = 20)
    private Role role;

    public User(String email, String passwordHash, String fullName, String phone, Role role) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.phone = phone;
        this.role = role;
    }
}
