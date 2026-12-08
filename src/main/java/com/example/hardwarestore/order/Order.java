package com.example.hardwarestore.order;

import com.example.hardwarestore.common.entity.BaseEntity;
import com.example.hardwarestore.product.Product;
import com.example.hardwarestore.user.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * A placed order. Created by checkout with status {@link OrderStatus#PENDING_PAYMENT};
 * the status only changes through {@link #changeStatus}, which follows {@link OrderStatus#canChangeTo}.
 */
@Getter
@Entity
@Table(name = "orders") // "order" is a reserved word in SQL
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order extends BaseEntity {

    @Column(name = "order_code", nullable = false, unique = true, length = 20)
    private String orderCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    /** Sum of the line totals, kept in sync by {@link #addItem}. */
    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Embedded
    private ShippingAddress shippingAddress;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<OrderItem> items = new ArrayList<>();

    /** Two requests changing the same order at once (e.g. cancel vs. payment): the second one fails. */
    @Version
    @Column(nullable = false)
    private Long version;

    public Order(String orderCode, User user, ShippingAddress shippingAddress) {
        this.orderCode = orderCode;
        this.user = user;
        this.shippingAddress = shippingAddress;
        this.status = OrderStatus.PENDING_PAYMENT;
        this.totalAmount = BigDecimal.ZERO;
    }

    /** Copies the product's current name and price into a new line. */
    public OrderItem addItem(Product product, int quantity) {
        OrderItem item = new OrderItem(this, product, quantity);
        items.add(item);
        totalAmount = totalAmount.add(item.getLineTotal());
        return item;
    }

    public int getTotalQuantity() {
        return items.stream().mapToInt(OrderItem::getQuantity).sum();
    }

    /** Safety net: services check {@link OrderStatus#canChangeTo} first and give the client a clear error. */
    public void changeStatus(OrderStatus newStatus) {
        if (!status.canChangeTo(newStatus)) {
            throw new IllegalStateException("Order %s cannot go from %s to %s".formatted(orderCode, status, newStatus));
        }
        status = newStatus;
    }
}
