package com.example.hardwarestore.auth;

import com.example.hardwarestore.user.Role;

/**
 * Who is making the current request, read from the access token.
 * <p>
 * This is the "principal" stored in Spring Security's context. Controllers get it with
 * {@code @AuthenticationPrincipal AuthenticatedUser user}. Building it from the token
 * (instead of loading the User row) means a normal request needs no database lookup to authenticate.
 */
public record AuthenticatedUser(Long id, String email, Role role) {
}
