package com.example.hardwarestore.cart;

import com.example.hardwarestore.cart.dto.CartResponse;
import com.example.hardwarestore.common.exception.BadRequestException;
import com.example.hardwarestore.common.exception.ConflictException;
import com.example.hardwarestore.common.exception.ResourceNotFoundException;
import com.example.hardwarestore.product.Product;
import com.example.hardwarestore.product.ProductRepository;
import com.example.hardwarestore.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cart rules:
 * <ul>
 *   <li>Each user has one cart, created on the first add (reading an empty cart writes nothing).</li>
 *   <li>A product appears once per cart; adding it again adds to the quantity.</li>
 *   <li>Quantity per product is 1..{@value #MAX_QUANTITY_PER_PRODUCT} and never more than the stock.</li>
 * </ul>
 * Stock is only checked here, not reserved: adding to the cart never changes a product's stock.
 */
@Service
@RequiredArgsConstructor
public class CartService {

    /** Stops one customer from emptying the stock of a product (e.g. scalpers buying all GPUs). */
    public static final int MAX_QUANTITY_PER_PRODUCT = 10;

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public CartResponse getCart(Long userId) {
        return cartRepository.findByUserId(userId)
                .map(CartResponse::from)
                .orElseGet(CartResponse::empty);
    }

    @Transactional
    public CartResponse addItem(Long userId, Long productId, int quantity) {
        // 400, not 404: the URL was found, but the body points to a product that doesn't exist.
        Product product = productRepository.findByIdAndActiveTrue(productId)
                .orElseThrow(() -> new BadRequestException("Product with id %d does not exist".formatted(productId)));
        Cart cart = getOrCreateCart(userId);

        cart.findItemForProduct(productId).ifPresentOrElse(
                item -> {
                    int newQuantity = item.getQuantity() + quantity;
                    checkQuantity(product, newQuantity);
                    item.setQuantity(newQuantity);
                },
                () -> {
                    checkQuantity(product, quantity);
                    // save() inserts right away, so the new item already has its id in the response.
                    cartItemRepository.save(cart.addItem(product, quantity));
                });
        return CartResponse.from(cart);
    }

    @Transactional
    public CartResponse updateItemQuantity(Long userId, Long itemId, int quantity) {
        Cart cart = findCart(userId, itemId);
        CartItem item = findItem(cart, itemId);
        if (!item.getProduct().isActive()) {
            throw new ConflictException("'%s' is no longer sold, please remove it from the cart"
                    .formatted(item.getProduct().getName()));
        }
        checkQuantity(item.getProduct(), quantity);
        item.setQuantity(quantity);
        return CartResponse.from(cart);
    }

    @Transactional
    public void removeItem(Long userId, Long itemId) {
        Cart cart = findCart(userId, itemId);
        cart.removeItem(findItem(cart, itemId));
    }

    /** Emptying a cart that was never created is fine: the result is the same. */
    @Transactional
    public void clearCart(Long userId) {
        cartRepository.findByUserId(userId).ifPresent(Cart::clear);
    }

    // ---------- helpers ----------

    private static void checkQuantity(Product product, int quantity) {
        if (quantity > MAX_QUANTITY_PER_PRODUCT) {
            throw new BadRequestException("You can have at most %d of one product in the cart"
                    .formatted(MAX_QUANTITY_PER_PRODUCT));
        }
        if (quantity > product.getStockQuantity()) {
            throw new ConflictException(product.getStockQuantity() == 0
                    ? "'%s' is out of stock".formatted(product.getName())
                    : "Only %d of '%s' left in stock".formatted(product.getStockQuantity(), product.getName()));
        }
    }

    private Cart getOrCreateCart(Long userId) {
        return cartRepository.findByUserId(userId)
                // getReferenceById: we only need the user's id for the foreign key, so no SELECT on users.
                .orElseGet(() -> cartRepository.save(new Cart(userRepository.getReferenceById(userId))));
    }

    /** No cart means the item can't be in it: same 404 as an item in someone else's cart. */
    private Cart findCart(Long userId, Long itemId) {
        return cartRepository.findByUserId(userId)
                .orElseThrow(() -> itemNotFound(itemId));
    }

    private static CartItem findItem(Cart cart, Long itemId) {
        return cart.findItem(itemId).orElseThrow(() -> itemNotFound(itemId));
    }

    private static ResourceNotFoundException itemNotFound(Long itemId) {
        return new ResourceNotFoundException("Cart item", "id", itemId);
    }
}
