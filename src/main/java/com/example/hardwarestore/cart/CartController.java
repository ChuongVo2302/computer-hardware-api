package com.example.hardwarestore.cart;

import com.example.hardwarestore.auth.AuthenticatedUser;
import com.example.hardwarestore.cart.dto.AddCartItemRequest;
import com.example.hardwarestore.cart.dto.CartResponse;
import com.example.hardwarestore.cart.dto.UpdateCartItemRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The logged-in customer's own cart (CUSTOMER role only, see SecurityConfig).
 * There is no cart id in the URL: the cart always belongs to the user in the token,
 * so nobody can read or change another user's cart.
 * Adding and updating return the whole cart, so the client can redraw it from one response.
 */
@Tag(name = "Cart")
@RestController
@RequestMapping("/api/v1/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;

    @Operation(summary = "Get my cart")
    @GetMapping
    public CartResponse getCart(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return cartService.getCart(currentUser.id());
    }

    @Operation(summary = "Add a product to my cart",
            description = "If the product is already in the cart, the quantity is added to it")
    @PostMapping("/items")
    public CartResponse addItem(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                @Valid @RequestBody AddCartItemRequest request) {
        return cartService.addItem(currentUser.id(), request.productId(), request.quantity());
    }

    @Operation(summary = "Change the quantity of a cart item")
    @PatchMapping("/items/{itemId}")
    public CartResponse updateItem(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                   @PathVariable Long itemId,
                                   @Valid @RequestBody UpdateCartItemRequest request) {
        return cartService.updateItemQuantity(currentUser.id(), itemId, request.quantity());
    }

    @Operation(summary = "Remove an item from my cart")
    @DeleteMapping("/items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeItem(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable Long itemId) {
        cartService.removeItem(currentUser.id(), itemId);
    }

    @Operation(summary = "Empty my cart")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearCart(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        cartService.clearCart(currentUser.id());
    }
}
