package com.example.hardwarestore.order;

import com.example.hardwarestore.common.dto.PageResponse;
import com.example.hardwarestore.order.dto.OrderResponse;
import com.example.hardwarestore.order.dto.OrderSummaryResponse;
import com.example.hardwarestore.order.dto.UpdateOrderStatusRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Everything under /api/v1/admin/** is ADMIN-only (see SecurityConfig). */
@Tag(name = "Admin - Orders")
@RestController
@RequestMapping("/api/v1/admin/orders")
@RequiredArgsConstructor
public class AdminOrderController {

    private final OrderService orderService;

    @Operation(summary = "List all orders (ADMIN)", description = "Newest first, optionally only one status")
    @GetMapping
    public PageResponse<OrderSummaryResponse> getAllOrders(@RequestParam(required = false) OrderStatus status,
                                                           @ParameterObject @PageableDefault(size = 20)
                                                           Pageable pageable) {
        return orderService.getAllOrders(status, pageable);
    }

    @Operation(summary = "Get any order (ADMIN)")
    @GetMapping("/{orderCode}")
    public OrderResponse getOrder(@PathVariable String orderCode) {
        return orderService.getOrder(orderCode);
    }

    @Operation(summary = "Change an order's status (ADMIN)",
            description = "PAID → SHIPPING → DELIVERED, or CANCELLED while waiting for payment (stock is given back)")
    @PatchMapping("/{orderCode}/status")
    public OrderResponse updateStatus(@PathVariable String orderCode,
                                      @Valid @RequestBody UpdateOrderStatusRequest request) {
        return orderService.updateStatus(orderCode, request.status());
    }
}
