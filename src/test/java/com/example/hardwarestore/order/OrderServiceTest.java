package com.example.hardwarestore.order;

import com.example.hardwarestore.brand.Brand;
import com.example.hardwarestore.cart.Cart;
import com.example.hardwarestore.cart.CartRepository;
import com.example.hardwarestore.category.Category;
import com.example.hardwarestore.common.exception.BadRequestException;
import com.example.hardwarestore.common.exception.ConflictException;
import com.example.hardwarestore.common.exception.ResourceNotFoundException;
import com.example.hardwarestore.order.dto.CheckoutRequest;
import com.example.hardwarestore.order.dto.OrderResponse;
import com.example.hardwarestore.order.event.OrderCancelledEvent;
import com.example.hardwarestore.order.event.OrderPaidEvent;
import com.example.hardwarestore.product.Product;
import com.example.hardwarestore.user.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final Long USER_ID = 1L;
    private static final String CODE = "HS-261209-ABCDEFGH";
    /** What getId() returns on a Mockito mock of User. */
    private static final Long MOCK_USER_ID = 0L;
    private static final CheckoutRequest SHIPPING = new CheckoutRequest(
            "  Jane Doe ", "+84 912 345 678", "1 Main Street", "Hanoi", "   ");

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private CartRepository cartRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private OrderService orderService;

    // ---------- checkout ----------

    @Test
    void checkout_takesStockCopiesPricesAndEmptiesCart() {
        Product gpu = product(7L, "500.00", 5);
        Product ram = product(8L, "49.99", 10);
        Cart cart = new Cart(mock(User.class));
        cart.addItem(gpu, 2);
        cart.addItem(ram, 1);
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));
        when(orderRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        OrderResponse response = orderService.checkout(USER_ID, SHIPPING);

        assertThat(response.status()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(response.orderCode()).matches("HS-\\d{6}-[A-Z2-9]{8}");
        assertThat(response.totalQuantity()).isEqualTo(3);
        assertThat(response.totalAmount()).isEqualByComparingTo("1049.99");
        assertThat(response.items()).extracting("productName").containsExactly("Product 7", "Product 8");
        assertThat(gpu.getStockQuantity()).isEqualTo(3);
        assertThat(ram.getStockQuantity()).isEqualTo(9);
        assertThat(cart.getItems()).isEmpty();
        // input is trimmed, a blank note is stored as no note
        assertThat(response.shipping().recipientName()).isEqualTo("Jane Doe");
        assertThat(response.shipping().note()).isNull();
    }

    @Test
    void checkout_laterPriceChangeDoesNotAlterTheOrder() {
        Product gpu = product(7L, "500.00", 5);
        Cart cart = new Cart(mock(User.class));
        cart.addItem(gpu, 1);
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));
        when(orderRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        orderService.checkout(USER_ID, SHIPPING);

        gpu.setPrice(new BigDecimal("999.00"));
        gpu.setName("Renamed GPU");

        Order order = captureSavedOrder();
        assertThat(order.getItems().getFirst().getUnitPrice()).isEqualByComparingTo("500.00");
        assertThat(order.getItems().getFirst().getProductName()).isEqualTo("Product 7");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("500.00");
    }

    @Test
    void checkout_unavailableItems_listsEveryProblemAndChangesNothing() {
        Product removed = product(7L, "10.00", 10);
        removed.setActive(false);
        Product soldOut = product(8L, "10.00", 0);
        Product lowStock = product(9L, "10.00", 1);
        Product fine = product(10L, "10.00", 10);
        Cart cart = new Cart(mock(User.class));
        cart.addItem(removed, 1);
        cart.addItem(soldOut, 1);
        cart.addItem(lowStock, 2);
        cart.addItem(fine, 2);
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> orderService.checkout(USER_ID, SHIPPING))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Some items in your cart cannot be ordered: 'Product 7' is no longer sold; "
                        + "'Product 8' is out of stock; only 1 of 'Product 9' left in stock");
        assertThat(fine.getStockQuantity()).isEqualTo(10);
        assertThat(cart.getItems()).hasSize(4);
        verify(orderRepository, never()).save(any());
    }

    @Test
    void checkout_emptyCart_throwsBadRequest() {
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.of(new Cart(mock(User.class))));

        assertThatThrownBy(() -> orderService.checkout(USER_ID, SHIPPING))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Your cart is empty");
        verifyNoInteractions(orderRepository);
    }

    @Test
    void checkout_noCartYet_throwsBadRequest() {
        when(cartRepository.findByUserId(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.checkout(USER_ID, SHIPPING))
                .isInstanceOf(BadRequestException.class);
    }

    // ---------- customer cancel ----------

    @Test
    void cancelMyOrder_waitingForPayment_cancelsAndGivesStockBack() {
        Product gpu = product(7L, "500.00", 3);
        Order order = order(gpu, 2);
        when(orderRepository.findByOrderCodeAndUserId(CODE, USER_ID)).thenReturn(Optional.of(order));

        OrderResponse response = orderService.cancelMyOrder(USER_ID, CODE);

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(gpu.getStockQuantity()).isEqualTo(5);
        verify(eventPublisher).publishEvent(new OrderCancelledEvent(CODE, MOCK_USER_ID, "cancelled by customer"));
    }

    @Test
    void cancelMyOrder_alreadyPaid_throwsConflictAndKeepsStock() {
        Product gpu = product(7L, "500.00", 3);
        Order order = order(gpu, 2);
        order.changeStatus(OrderStatus.PAID);
        when(orderRepository.findByOrderCodeAndUserId(CODE, USER_ID)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelMyOrder(USER_ID, CODE))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Only orders waiting for payment can be cancelled, this order is PAID");
        assertThat(gpu.getStockQuantity()).isEqualTo(3);
    }

    @Test
    void getMyOrder_otherUsersOrMissing_throwsNotFound() {
        when(orderRepository.findByOrderCodeAndUserId(CODE, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getMyOrder(USER_ID, CODE))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Order not found with code '%s'".formatted(CODE));
    }

    // ---------- payment ----------

    @Test
    void markPaid_setsPaidAndPublishesEvent() {
        Order order = order(product(7L, "500.00", 3), 2);

        orderService.markPaid(order);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        verify(eventPublisher).publishEvent(new OrderPaidEvent(CODE, MOCK_USER_ID, new BigDecimal("1000.00")));
    }

    @Test
    void cancelUnpaid_givesStockBackAndPublishesReason() {
        Product gpu = product(7L, "500.00", 3);
        Order order = order(gpu, 2);

        orderService.cancelUnpaid(order, "payment failed: Card declined");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(gpu.getStockQuantity()).isEqualTo(5);
        verify(eventPublisher).publishEvent(new OrderCancelledEvent(CODE, MOCK_USER_ID, "payment failed: Card declined"));
    }

    @Test
    void cancelExpiredOrders_cancelsEveryUnpaidOrderFound() {
        Product gpu = product(7L, "500.00", 3);
        Product ram = product(8L, "50.00", 0);
        Instant cutoff = Instant.parse("2026-12-09T10:00:00Z");
        when(orderRepository.findByStatusAndCreatedAtBefore(OrderStatus.PENDING_PAYMENT, cutoff))
                .thenReturn(List.of(order(gpu, 2), order(ram, 1)));

        int cancelled = orderService.cancelExpiredOrders(cutoff);

        assertThat(cancelled).isEqualTo(2);
        assertThat(gpu.getStockQuantity()).isEqualTo(5);
        assertThat(ram.getStockQuantity()).isEqualTo(1);
        verify(eventPublisher, times(2))
                .publishEvent(new OrderCancelledEvent(CODE, MOCK_USER_ID, "payment not received in time"));
    }

    // ---------- admin status changes ----------

    @Test
    void updateStatus_followsShippingFlow() {
        Order order = order(product(7L, "500.00", 3), 1);
        order.changeStatus(OrderStatus.PAID);
        when(orderRepository.findByOrderCode(CODE)).thenReturn(Optional.of(order));

        orderService.updateStatus(CODE, OrderStatus.SHIPPING);
        orderService.updateStatus(CODE, OrderStatus.DELIVERED);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.DELIVERED);
    }

    @Test
    void updateStatus_adminCancelsUnpaidOrder_givesStockBack() {
        Product gpu = product(7L, "500.00", 3);
        Order order = order(gpu, 2);
        when(orderRepository.findByOrderCode(CODE)).thenReturn(Optional.of(order));

        orderService.updateStatus(CODE, OrderStatus.CANCELLED);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(gpu.getStockQuantity()).isEqualTo(5);
    }

    @Test
    void updateStatus_toPaid_isRefused() {
        assertThatThrownBy(() -> orderService.updateStatus(CODE, OrderStatus.PAID))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("An order becomes PAID only when its payment succeeds");
        verifyNoInteractions(orderRepository);
    }

    @ParameterizedTest
    @CsvSource({
            "PENDING_PAYMENT, SHIPPING",  // not paid yet
            "PENDING_PAYMENT, DELIVERED",
            "PAID, CANCELLED",            // would need a refund
            "PAID, DELIVERED",            // skips shipping
            "SHIPPING, SHIPPING",
            "DELIVERED, CANCELLED",       // final state
            "CANCELLED, SHIPPING",        // final state
    })
    void updateStatus_invalidChange_throwsConflict(OrderStatus from, OrderStatus to) {
        Product gpu = product(7L, "500.00", 3);
        Order order = order(gpu, 1);
        ReflectionTestUtils.setField(order, "status", from);
        when(orderRepository.findByOrderCode(CODE)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(CODE, to))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Cannot change order status from %s to %s".formatted(from, to));
        assertThat(order.getStatus()).isEqualTo(from);
        assertThat(gpu.getStockQuantity()).isEqualTo(3);
    }

    // ---------- helpers ----------

    private Order captureSavedOrder() {
        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(captor.capture());
        return captor.getValue();
    }

    /** An order that already went through checkout: the stock was already taken. */
    private static Order order(Product product, int quantity) {
        Order order = new Order(CODE, mock(User.class),
                new ShippingAddress("Jane Doe", "0912345678", "1 Main Street", "Hanoi", null));
        order.addItem(product, quantity);
        return order;
    }

    private static Product product(Long id, String price, int stock) {
        Product product = new Product("SKU-" + id, new Category("CPU", "cpu", null), new Brand("AMD", "amd"));
        ReflectionTestUtils.setField(product, "id", id); // normally set by the database
        product.setName("Product " + id);
        product.setSlug("product-" + id);
        product.setPrice(new BigDecimal(price));
        product.setStockQuantity(stock);
        return product;
    }
}
