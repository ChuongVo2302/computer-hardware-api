package com.example.hardwarestore.user.dto;

import com.example.hardwarestore.user.Role;
import com.example.hardwarestore.user.User;

import java.time.Instant;

/** What the API shows about a user. Never includes the password hash. */
public record UserResponse(
        Long id,
        String email,
        String fullName,
        String phone,
        Role role,
        Instant createdAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getPhone(),
                user.getRole(),
                user.getCreatedAt()
        );
    }
}
