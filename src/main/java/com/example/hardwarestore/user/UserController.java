package com.example.hardwarestore.user;

import com.example.hardwarestore.auth.AuthenticatedUser;
import com.example.hardwarestore.user.dto.UpdateProfileRequest;
import com.example.hardwarestore.user.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Users")
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @Operation(summary = "Get the logged-in user's profile")
    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return userService.getProfile(currentUser.id());
    }

    @Operation(summary = "Update the logged-in user's name and phone")
    @PutMapping("/me")
    public UserResponse updateMe(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                 @Valid @RequestBody UpdateProfileRequest request) {
        return userService.updateProfile(currentUser.id(), request);
    }
}
