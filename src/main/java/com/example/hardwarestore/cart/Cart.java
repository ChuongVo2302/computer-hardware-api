package com.example.hardwarestore.cart;

import com.example.hardwarestore.common.entity.BaseEntity;
import com.example.hardwarestore.product.Product;
import com.example.hardwarestore.user.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The shopping cart of one user. Items are owned by the cart: removing an item from {@link #items}
 * deletes its row ({@code orphanRemoval}), so the service never deletes items through a repository.
 */
@Getter
@Entity
@Table(name = "carts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Cart extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @OneToMany(mappedBy = "cart", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id") // oldest item first, so the list does not jump around between requests
    private List<CartItem> items = new ArrayList<>();

    public Cart(User user) {
        this.user = user;
    }

    public Optional<CartItem> findItem(Long itemId) {
        return items.stream().filter(item -> Objects.equals(item.getId(), itemId)).findFirst();
    }

    public Optional<CartItem> findItemForProduct(Long productId) {
        return items.stream().filter(item -> Objects.equals(item.getProduct().getId(), productId)).findFirst();
    }

    public CartItem addItem(Product product, int quantity) {
        CartItem item = new CartItem(this, product, quantity);
        items.add(item);
        return item;
    }

    public void removeItem(CartItem item) {
        items.remove(item);
    }

    public void clear() {
        items.clear();
    }
}
