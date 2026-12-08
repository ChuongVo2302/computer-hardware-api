package com.example.hardwarestore.order;

import com.example.hardwarestore.cart.Cart;
import com.example.hardwarestore.cart.CartItem;
import com.example.hardwarestore.cart.CartRepository;
import com.example.hardwarestore.common.dto.PageResponse;
import com.example.hardwarestore.common.exception.BadRequestException;
import com.example.hardwarestore.common.exception.ConflictException;
import com.example.hardwarestore.common.exception.ResourceNotFoundException;
import com.example.hardwarestore.order.dto.CheckoutRequest;
import com.example.hardwarestore.order.dto.OrderResponse;
import com.example.hardwarestore.order.dto.OrderSummaryResponse;
import com.example.hardwarestore.order.event.OrderCancelledEvent;
import com.example.hardwarestore.order.event.OrderPaidEvent;
import com.example.hardwarestore.product.Product;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Checkout and order life cycle.
 * <p>
 * Stock: checkout takes it, cancelling gives it back. Two customers buying the last unit at the same moment
 * both read stock 1, but {@code @Version} on Product lets only the first update commit; the second gets 409
 * and, on retry, sees that the product is out of stock. No database row locks are held while waiting.
 * <p>
 * Every move to PAID or CANCELLED publishes an {@link OrderPaidEvent} / {@link OrderCancelledEvent}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    /** Lists always show the newest orders first (id breaks ties so paging is stable). */
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final OrderRepository orderRepository;
    private final CartRepository cartRepository;
    private final ApplicationEventPublisher eventPublisher;

    // ---------- customer ----------

    /**
     * Turns the cart into an order in one transaction: either everything happens
     * (order created, stock taken, cart emptied) or nothing does.
     */
    @Transactional
    public OrderResponse checkout(Long userId, CheckoutRequest request) {
        Cart cart = cartRepository.findByUserId(userId)
                .filter(c -> !c.getItems().isEmpty())
                .orElseThrow(() -> new BadRequestException("Your cart is empty"));

        // Report every problem at once, so the customer can fix the cart in one go.
        List<String> problems = cart.getItems().stream()
                .filter(item -> !item.isAvailable())
                .map(OrderService::describeProblem)
                .toList();
        if (!problems.isEmpty()) {
            throw new ConflictException("Some items in your cart cannot be ordered: " + String.join("; ", problems));
        }

        Order order = new Order(OrderCodes.generate(), cart.getUser(), toShippingAddress(request));
        for (CartItem item : cart.getItems()) {
            Product product = item.getProduct();
            product.setStockQuantity(product.getStockQuantity() - item.getQuantity());
            order.addItem(product, item.getQuantity()); // copies name and current price
        }
        cart.clear();
        return OrderResponse.from(orderRepository.save(order));
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> getMyOrders(Long userId, Pageable pageable) {
        return PageResponse.from(orderRepository.findByUserId(userId, newestFirst(pageable))
                .map(OrderSummaryResponse::from));
    }

    @Transactional(readOnly = true)
    public OrderResponse getMyOrder(Long userId, String orderCode) {
        return OrderResponse.from(findMyOrder(userId, orderCode));
    }

    /** A customer can only cancel before paying; after that it would need a refund. */
    @Transactional
    public OrderResponse cancelMyOrder(Long userId, String orderCode) {
        Order order = findMyOrder(userId, orderCode);
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ConflictException("Only orders waiting for payment can be cancelled, this order is %s"
                    .formatted(order.getStatus()));
        }
        cancel(order, "cancelled by customer");
        return OrderResponse.from(order);
    }

    // ---------- payment ----------

    /**
     * Called by the payment flow when the money arrived. {@code MANDATORY}: must run inside the caller's
     * transaction, so the payment and the order are saved together or not at all.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void markPaid(Order order) {
        order.changeStatus(OrderStatus.PAID);
        eventPublisher.publishEvent(new OrderPaidEvent(order.getOrderCode(), order.getUser().getId(),
                order.getTotalAmount()));
    }

    /** Called by the payment flow when the payment failed: the order is cancelled and its stock given back. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelUnpaid(Order order, String reason) {
        cancel(order, reason);
    }

    /**
     * Cancels orders still waiting for payment that were placed before {@code placedBefore}, so unpaid
     * orders do not hold stock forever. Runs as one transaction: if a payment changes one of these orders
     * at the same moment, the whole batch rolls back (409 from @Version) and the next run tries again.
     *
     * @return how many orders were cancelled
     */
    @Transactional
    public int cancelExpiredOrders(Instant placedBefore) {
        List<Order> expired = orderRepository.findByStatusAndCreatedAtBefore(OrderStatus.PENDING_PAYMENT,
                placedBefore);
        expired.forEach(order -> cancel(order, "payment not received in time"));
        return expired.size();
    }

    // ---------- admin ----------

    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> getAllOrders(OrderStatus status, Pageable pageable) {
        Pageable sorted = newestFirst(pageable);
        return PageResponse.from((status == null
                ? orderRepository.findAll(sorted)
                : orderRepository.findByStatus(status, sorted))
                .map(OrderSummaryResponse::from));
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(String orderCode) {
        return OrderResponse.from(findOrder(orderCode));
    }

    /**
     * Admin moves an order along: PAID → SHIPPING → DELIVERED, or cancels one that is not paid yet.
     * PAID cannot be set by hand: only a successful payment does that ({@link #markPaid}).
     */
    @Transactional
    public OrderResponse updateStatus(String orderCode, OrderStatus newStatus) {
        if (newStatus == OrderStatus.PAID) {
            throw new BadRequestException("An order becomes PAID only when its payment succeeds");
        }
        Order order = findOrder(orderCode);
        if (!order.getStatus().canChangeTo(newStatus)) {
            throw new ConflictException("Cannot change order status from %s to %s"
                    .formatted(order.getStatus(), newStatus));
        }
        if (newStatus == OrderStatus.CANCELLED) {
            cancel(order, "cancelled by the shop");
        } else {
            order.changeStatus(newStatus);
        }
        return OrderResponse.from(order);
    }

    // ---------- helpers ----------

    /** Gives the stock back. Also for products removed from the catalog since: the units still exist. */
    private void cancel(Order order, String reason) {
        order.changeStatus(OrderStatus.CANCELLED);
        for (OrderItem item : order.getItems()) {
            Product product = item.getProduct();
            product.setStockQuantity(product.getStockQuantity() + item.getQuantity());
        }
        log.info("Order {} cancelled: {}", order.getOrderCode(), reason);
        eventPublisher.publishEvent(new OrderCancelledEvent(order.getOrderCode(), order.getUser().getId(), reason));
    }

    private static String describeProblem(CartItem item) {
        Product product = item.getProduct();
        if (!product.isActive()) {
            return "'%s' is no longer sold".formatted(product.getName());
        }
        return product.getStockQuantity() == 0
                ? "'%s' is out of stock".formatted(product.getName())
                : "only %d of '%s' left in stock".formatted(product.getStockQuantity(), product.getName());
    }

    private static ShippingAddress toShippingAddress(CheckoutRequest request) {
        String note = request.note() == null || request.note().isBlank() ? null : request.note().trim();
        return new ShippingAddress(request.recipientName().trim(), request.phone().trim(),
                request.addressLine().trim(), request.city().trim(), note);
    }

    private static Pageable newestFirst(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), NEWEST_FIRST);
    }

    /** Someone else's order gives the same 404 as a missing one: we don't reveal that the code exists. */
    private Order findMyOrder(Long userId, String orderCode) {
        return orderRepository.findByOrderCodeAndUserId(orderCode, userId)
                .orElseThrow(() -> orderNotFound(orderCode));
    }

    private Order findOrder(String orderCode) {
        return orderRepository.findByOrderCode(orderCode).orElseThrow(() -> orderNotFound(orderCode));
    }

    private static ResourceNotFoundException orderNotFound(String orderCode) {
        return new ResourceNotFoundException("Order", "code", orderCode);
    }
}
