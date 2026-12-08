package com.example.hardwarestore.order;

import com.example.hardwarestore.auth.AuthenticatedUser;
import com.example.hardwarestore.common.dto.PageResponse;
import com.example.hardwarestore.order.dto.CheckoutRequest;
import com.example.hardwarestore.order.dto.OrderResponse;
import com.example.hardwarestore.order.dto.OrderSummaryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The logged-in customer's own orders (CUSTOMER role only, see SecurityConfig).
 * Orders are looked up by code together with the user from the token, so nobody can open another user's order.
 */
@Tag(name = "Orders")
@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @Operation(summary = "Place an order from my cart",
            description = "Takes the stock, copies current prices into the order and empties the cart. "
                    + "The order waits for payment (PENDING_PAYMENT).")
    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse checkout(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                  @Valid @RequestBody CheckoutRequest request) {
        return orderService.checkout(currentUser.id(), request);
    }

    @Operation(summary = "List my orders", description = "Newest first; sort parameters are ignored")
    @GetMapping
    public PageResponse<OrderSummaryResponse> getMyOrders(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                          @ParameterObject @PageableDefault(size = 20)
                                                          Pageable pageable) {
        return orderService.getMyOrders(currentUser.id(), pageable);
    }

    @Operation(summary = "Get one of my orders")
    @GetMapping("/{orderCode}")
    public OrderResponse getMyOrder(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                    @PathVariable String orderCode) {
        return orderService.getMyOrder(currentUser.id(), orderCode);
    }

    @Operation(summary = "Cancel my order", description = "Only while it is waiting for payment; the stock is given back")
    @PostMapping("/{orderCode}/cancel")
    public OrderResponse cancelMyOrder(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                       @PathVariable String orderCode) {
        return orderService.cancelMyOrder(currentUser.id(), orderCode);
    }
}
