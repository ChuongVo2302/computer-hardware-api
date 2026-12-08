package com.example.hardwarestore.order.dto;

import com.example.hardwarestore.order.Order;
import com.example.hardwarestore.order.OrderStatus;
import com.example.hardwarestore.order.ShippingAddress;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Full order details. {@code customerId} lets an admin see whose order it is. */
public record OrderResponse(
        String orderCode,
        OrderStatus status,
        Long customerId,
        List<OrderItemResponse> items,
        int totalQuantity,
        BigDecimal totalAmount,
        Shipping shipping,
        Instant createdAt,
        Instant updatedAt
) {
    public record Shipping(String recipientName, String phone, String addressLine, String city, String note) {
        static Shipping from(ShippingAddress address) {
            return new Shipping(address.recipientName(), address.phone(), address.addressLine(),
                    address.city(), address.note());
        }
    }

    public static OrderResponse from(Order order) {
        return new OrderResponse(
                order.getOrderCode(),
                order.getStatus(),
                // getId() on a lazy proxy does not load the user: Hibernate already knows the id.
                order.getUser().getId(),
                order.getItems().stream().map(OrderItemResponse::from).toList(),
                order.getTotalQuantity(),
                order.getTotalAmount(),
                Shipping.from(order.getShippingAddress()),
                order.getCreatedAt(),
                order.getUpdatedAt()
        );
    }
}
