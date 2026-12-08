package com.example.hardwarestore.user;

/**
 * What a user is allowed to do. Spring Security sees these as authorities "ROLE_CUSTOMER" / "ROLE_ADMIN".
 */
public enum Role {
    CUSTOMER,
    ADMIN
}
