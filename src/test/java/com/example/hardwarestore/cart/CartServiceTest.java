package com.example.hardwarestore.cart;

import com.example.hardwarestore.brand.Brand;
import com.example.hardwarestore.cart.dto.CartResponse;
import com.example.hardwarestore.category.Category;
import com.example.hardwarestore.common.exception.BadRequestException;
import com.example.hardwarestore.common.exception.ConflictException;
import com.example.hardwarestore.common.exception.ResourceNotFoundException;
import com.example.hardwarestore.product.Product;
import com.example.hardwarestore.product.ProductRepository;
import com.example.hardwarestore.user.User;
import com.example.hardwarestore.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    private static final Long USER_ID = 1L;

    @Mock
    private CartRepository cartRepository;
    @Mock
    private CartItemRepository cartItemRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private CartService cartService;

    // ---------- read ----------

    @Test
    void getCart_noCartYet_returnsEmptyCartWithoutCreatingOne() {
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.empty());

        CartResponse response = cartService.getCart(USER_ID);

        assertThat(response.items()).isEmpty();
        assertThat(response.subtotal()).isEqualByComparingTo("0");
        verify(cartRepository, never()).save(any());
    }

    @Test
    void getCart_addsUpQuantitiesAndLineTotals() {
        Cart cart = new Cart(null);
        cart.addItem(product(7L, "100.00", 10), 2);
        cart.addItem(product(8L, "49.99", 10), 1);
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));

        CartResponse response = cartService.getCart(USER_ID);

        assertThat(response.totalQuantity()).isEqualTo(3);
        assertThat(response.items().getFirst().lineTotal()).isEqualByComparingTo("200.00");
        assertThat(response.subtotal()).isEqualByComparingTo("249.99");
    }

    @Test
    void getCart_productRemovedOrStockTooLow_itemIsMarkedUnavailable() {
        Product removed = product(7L, "10.00", 10);
        removed.setActive(false);
        Cart cart = new Cart(null);
        cart.addItem(removed, 1);
        cart.addItem(product(8L, "10.00", 1), 2); // stock dropped after it was added
        cart.addItem(product(9L, "10.00", 5), 2);
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));

        CartResponse response = cartService.getCart(USER_ID);

        assertThat(response.items()).extracting("available").containsExactly(false, false, true);
    }

    // ---------- add ----------

    @Test
    void addItem_firstItem_createsCartForUser() {
        Product product = product(7L, "100.00", 5);
        User user = mock(User.class);
        when(productRepository.findByIdAndActiveTrue(7L)).thenReturn(Optional.of(product));
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.empty());
        when(userRepository.getReferenceById(USER_ID)).thenReturn(user);
        when(cartRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        CartResponse response = cartService.addItem(USER_ID, 7L, 2);

        verify(cartRepository).save(any(Cart.class));
        verify(cartItemRepository).save(any(CartItem.class));
        assertThat(response.items()).singleElement()
                .satisfies(item -> {
                    assertThat(item.productId()).isEqualTo(7L);
                    assertThat(item.quantity()).isEqualTo(2);
                });
    }

    @Test
    void addItem_sameProductTwice_mergesIntoOneLine() {
        Product product = product(7L, "100.00", 10);
        Cart cart = new Cart(null);
        cart.addItem(product, 2);
        when(productRepository.findByIdAndActiveTrue(7L)).thenReturn(Optional.of(product));
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));

        CartResponse response = cartService.addItem(USER_ID, 7L, 3);

        assertThat(cart.getItems()).singleElement().extracting(CartItem::getQuantity).isEqualTo(5);
        assertThat(response.subtotal()).isEqualByComparingTo("500.00");
        verify(cartItemRepository, never()).save(any());
    }

    @Test
    void addItem_mergedQuantityAboveLimit_throwsBadRequest() {
        Product product = product(7L, "100.00", 50);
        Cart cart = new Cart(null);
        cart.addItem(product, 8);
        when(productRepository.findByIdAndActiveTrue(7L)).thenReturn(Optional.of(product));
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> cartService.addItem(USER_ID, 7L, 3))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("You can have at most 10 of one product in the cart");
        assertThat(cart.getItems().getFirst().getQuantity()).isEqualTo(8);
    }

    @Test
    void addItem_moreThanInStock_throwsConflict() {
        Product product = product(7L, "100.00", 3);
        Cart cart = new Cart(null);
        cart.addItem(product, 2);
        when(productRepository.findByIdAndActiveTrue(7L)).thenReturn(Optional.of(product));
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> cartService.addItem(USER_ID, 7L, 2))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Only 3 of 'Product 7' left in stock");
    }

    @Test
    void addItem_outOfStock_throwsConflictAndCreatesNothing() {
        when(productRepository.findByIdAndActiveTrue(7L)).thenReturn(Optional.of(product(7L, "100.00", 0)));
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(new Cart(null)));

        assertThatThrownBy(() -> cartService.addItem(USER_ID, 7L, 1))
                .isInstanceOf(ConflictException.class)
                .hasMessage("'Product 7' is out of stock");
        verify(cartItemRepository, never()).save(any());
    }

    @Test
    void addItem_unknownOrRemovedProduct_throwsBadRequest() {
        when(productRepository.findByIdAndActiveTrue(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.addItem(USER_ID, 99L, 1))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Product with id 99 does not exist");
        verifyNoInteractions(cartRepository);
    }

    // ---------- update / remove / clear ----------

    @Test
    void updateItemQuantity_setsExactQuantity() {
        Cart cart = new Cart(null);
        CartItem item = withId(cart.addItem(product(7L, "100.00", 10), 5), 20L);
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));

        cartService.updateItemQuantity(USER_ID, 20L, 1);

        assertThat(item.getQuantity()).isEqualTo(1);
    }

    @Test
    void updateItemQuantity_itemNotInMyCart_throwsNotFound() {
        Cart cart = new Cart(null);
        withId(cart.addItem(product(7L, "100.00", 10), 1), 20L);
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> cartService.updateItemQuantity(USER_ID, 999L, 2))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Cart item not found with id '999'");
    }

    @Test
    void updateItemQuantity_productNoLongerSold_throwsConflict() {
        Product product = product(7L, "100.00", 10);
        product.setActive(false);
        Cart cart = new Cart(null);
        withId(cart.addItem(product, 1), 20L);
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> cartService.updateItemQuantity(USER_ID, 20L, 2))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("no longer sold");
    }

    @Test
    void removeItem_noCart_throwsNotFound() {
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.removeItem(USER_ID, 20L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void removeItem_removesOnlyThatItem() {
        Cart cart = new Cart(null);
        withId(cart.addItem(product(7L, "100.00", 10), 1), 20L);
        withId(cart.addItem(product(8L, "100.00", 10), 1), 21L);
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));

        cartService.removeItem(USER_ID, 20L);

        assertThat(cart.getItems()).extracting(CartItem::getId).containsExactly(21L);
    }

    @Test
    void clearCart_removesAllItems() {
        Cart cart = new Cart(null);
        cart.addItem(product(7L, "100.00", 10), 1);
        cart.addItem(product(8L, "100.00", 10), 1);
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));

        cartService.clearCart(USER_ID);

        assertThat(cart.getItems()).isEmpty();
    }

    // ---------- helpers ----------

    private static Product product(Long id, String price, int stock) {
        Product product = new Product("SKU-" + id, new Category("CPU", "cpu", null), new Brand("AMD", "amd"));
        ReflectionTestUtils.setField(product, "id", id); // normally set by the database
        product.setName("Product " + id);
        product.setSlug("product-" + id);
        product.setPrice(new BigDecimal(price));
        product.setStockQuantity(stock);
        return product;
    }

    private static CartItem withId(CartItem item, Long id) {
        ReflectionTestUtils.setField(item, "id", id);
        return item;
    }
}
