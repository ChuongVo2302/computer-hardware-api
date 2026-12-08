package com.example.hardwarestore.payment;

import com.example.hardwarestore.brand.Brand;
import com.example.hardwarestore.category.Category;
import com.example.hardwarestore.common.exception.ConflictException;
import com.example.hardwarestore.common.exception.ResourceNotFoundException;
import com.example.hardwarestore.order.Order;
import com.example.hardwarestore.order.OrderRepository;
import com.example.hardwarestore.order.OrderService;
import com.example.hardwarestore.order.OrderStatus;
import com.example.hardwarestore.order.ShippingAddress;
import com.example.hardwarestore.payment.dto.CreatePaymentRequest;
import com.example.hardwarestore.payment.dto.PaymentResponse;
import com.example.hardwarestore.payment.provider.PaymentProvider;
import com.example.hardwarestore.payment.provider.PaymentProvider.ProviderPayment;
import com.example.hardwarestore.payment.provider.PaymentProvider.WebhookEvent;
import com.example.hardwarestore.product.Product;
import com.example.hardwarestore.user.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final Long USER_ID = 1L;
    private static final String CODE = "HS-261209-ABCDEFGH";
    private static final String TX = "MOCK-123";
    private static final HttpHeaders HEADERS = new HttpHeaders();

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderService orderService;
    @Mock
    private PaymentProvider paymentProvider;

    @InjectMocks
    private PaymentService paymentService;

    // ---------- create ----------

    @Test
    void createPayment_orderWaitingForPayment_chargesTheOrderTotal() {
        Order order = order();
        when(orderRepository.findByOrderCodeAndUserId(CODE, USER_ID)).thenReturn(Optional.of(order));
        when(paymentProvider.createPayment(CODE, new BigDecimal("1000.00"), PaymentMethod.CARD))
                .thenReturn(new ProviderPayment(TX, "https://pay.example/" + TX));
        when(paymentRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        PaymentResponse response = paymentService.createPayment(USER_ID, new CreatePaymentRequest(CODE, PaymentMethod.CARD));

        assertThat(response.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(response.amount()).isEqualByComparingTo("1000.00");
        assertThat(response.transactionId()).isEqualTo(TX);
        assertThat(response.checkoutUrl()).isEqualTo("https://pay.example/" + TX);
        assertThat(response.orderCode()).isEqualTo(CODE);
    }

    @Test
    void createPayment_orderNotWaitingForPayment_throwsConflict() {
        Order order = order();
        order.changeStatus(OrderStatus.CANCELLED);
        when(orderRepository.findByOrderCodeAndUserId(CODE, USER_ID)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> paymentService.createPayment(USER_ID, new CreatePaymentRequest(CODE, PaymentMethod.CARD)))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Only orders waiting for payment can be paid, this order is CANCELLED");
        verifyNoInteractions(paymentProvider);
    }

    @Test
    void createPayment_paymentAlreadyStarted_throwsConflict() {
        Order order = order();
        when(orderRepository.findByOrderCodeAndUserId(CODE, USER_ID)).thenReturn(Optional.of(order));
        when(paymentRepository.existsByOrderId(order.getId())).thenReturn(true);

        assertThatThrownBy(() -> paymentService.createPayment(USER_ID, new CreatePaymentRequest(CODE, PaymentMethod.CARD)))
                .isInstanceOf(ConflictException.class)
                .hasMessage("A payment for order %s was already started".formatted(CODE));
        verifyNoInteractions(paymentProvider);
    }

    @Test
    void createPayment_someoneElsesOrder_throwsNotFound() {
        when(orderRepository.findByOrderCodeAndUserId(CODE, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.createPayment(USER_ID, new CreatePaymentRequest(CODE, PaymentMethod.CARD)))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(paymentProvider);
    }

    // ---------- webhook ----------

    @Test
    void webhook_success_marksPaymentSucceededAndOrderPaid() {
        Payment payment = pendingPayment(order());
        webhookSays(new WebhookEvent(TX, true, null), payment);

        PaymentResponse response = paymentService.handleWebhook("{}", HEADERS);

        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(payment.getPaidAt()).isNotNull();
        verify(orderService).markPaid(payment.getOrder());
    }

    @Test
    void webhook_failure_marksPaymentFailedAndCancelsOrder() {
        Payment payment = pendingPayment(order());
        webhookSays(new WebhookEvent(TX, false, "Card declined"), payment);

        PaymentResponse response = paymentService.handleWebhook("{}", HEADERS);

        assertThat(response.status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(response.failureReason()).isEqualTo("Card declined");
        assertThat(payment.getPaidAt()).isNull();
        verify(orderService).cancelUnpaid(payment.getOrder(), "payment failed: Card declined");
    }

    @Test
    void webhook_deliveredTwice_secondDeliveryChangesNothing() {
        Payment payment = pendingPayment(order());
        payment.markSucceeded(Instant.parse("2026-12-09T10:00:00Z"));
        webhookSays(new WebhookEvent(TX, false, "late failure"), payment);

        PaymentResponse response = paymentService.handleWebhook("{}", HEADERS);

        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCEEDED);
        verifyNoInteractions(orderService);
    }

    @Test
    void webhook_successForOrderCancelledMeanwhile_recordsMoneyButKeepsOrderCancelled() {
        Order order = order();
        order.changeStatus(OrderStatus.CANCELLED); // e.g. expired while the customer was paying
        Payment payment = pendingPayment(order);
        webhookSays(new WebhookEvent(TX, true, null), payment);

        PaymentResponse response = paymentService.handleWebhook("{}", HEADERS);

        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        verifyNoInteractions(orderService);
    }

    @Test
    void webhook_unknownTransaction_throwsNotFound() {
        when(paymentProvider.readWebhook("{}", HEADERS)).thenReturn(new WebhookEvent("MOCK-unknown", true, null));
        when(paymentRepository.findByProviderTransactionId("MOCK-unknown")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.handleWebhook("{}", HEADERS))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(orderService);
    }

    // ---------- helpers ----------

    private void webhookSays(WebhookEvent event, Payment payment) {
        when(paymentProvider.readWebhook("{}", HEADERS)).thenReturn(event);
        when(paymentRepository.findByProviderTransactionId(TX)).thenReturn(Optional.of(payment));
    }

    private static Payment pendingPayment(Order order) {
        return new Payment(order, PaymentMethod.CARD, TX, "https://pay.example/" + TX);
    }

    /** An order of 2 x 500.00 waiting for payment. */
    private static Order order() {
        Product product = new Product("SKU-7", new Category("GPU", "gpu", null), new Brand("AMD", "amd"));
        ReflectionTestUtils.setField(product, "id", 7L);
        product.setName("Product 7");
        product.setPrice(new BigDecimal("500.00"));
        product.setStockQuantity(3);
        Order order = new Order(CODE, mock(User.class),
                new ShippingAddress("Jane Doe", "0912345678", "1 Main Street", "Hanoi", null));
        ReflectionTestUtils.setField(order, "id", 42L);
        order.addItem(product, 2);
        return order;
    }
}
