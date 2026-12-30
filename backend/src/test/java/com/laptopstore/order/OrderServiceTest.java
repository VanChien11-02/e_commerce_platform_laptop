package com.laptopstore.order;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.inventory.exception.InventoryErrorCode;
import com.laptopstore.order.dto.CompleteReturnLineRequest;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.entity.Order;
import com.laptopstore.order.entity.OrderItem;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.OrderStatusHistory;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.entity.PaymentStatus;
import com.laptopstore.order.exception.OrderErrorCode;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.port.OrderInventoryPort;
import com.laptopstore.order.port.OrderRefundPort;
import com.laptopstore.order.port.ReturnStockLineCommand;
import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.repository.OrderItemRepository;
import com.laptopstore.order.repository.OrderReadRepository;
import com.laptopstore.order.repository.OrderRepository;
import com.laptopstore.order.repository.OrderStatusHistoryRepository;
import com.laptopstore.order.service.OrderResponseAssembler;
import com.laptopstore.order.service.OrderService;
import com.laptopstore.payment.exception.PaymentErrorCode;
import com.laptopstore.review.repository.ReviewRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-26T03:10:00Z");
    private static final Instant PAY_BY = Instant.parse("2026-12-26T03:15:00Z");
    private static final Instant HOLD_UNTIL = Instant.parse("2026-12-26T03:30:00Z");

    private static final OrderActor CUSTOMER = new OrderActor(10L, "buyer@test.vn", "Khách A", "CUSTOMER");
    private static final OrderActor OTHER_CUSTOMER = new OrderActor(11L, "other@test.vn", "Khách B", "CUSTOMER");
    private static final OrderActor ADMIN = new OrderActor(99L, "admin@test.vn", "Admin", "ADMIN");

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderItemRepository orderItemRepository;

    @Mock
    private OrderStatusHistoryRepository historyRepository;

    @Mock
    private OrderReadRepository orderReadRepository;

    @Mock
    private ReviewRepository reviewRepository;

    @Mock
    private OrderInventoryPort inventoryPort;

    @Mock
    private OrderRefundPort refundPort;

    @Mock
    private OrderClock orderClock;

    private OrderService orderService;

    @BeforeEach
    void setUp() {
        OrderResponseAssembler assembler = new OrderResponseAssembler(
            orderItemRepository,
            historyRepository,
            orderReadRepository,
            reviewRepository,
            orderClock
        );
        orderService = new OrderService(
            orderRepository,
            orderItemRepository,
            historyRepository,
            orderReadRepository,
            inventoryPort,
            refundPort,
            orderClock,
            assembler
        );
        lenient().when(orderClock.now()).thenReturn(NOW);
        lenient().when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(historyRepository.saveAndFlush(any(OrderStatusHistory.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(orderItemRepository.findByOrderIdInOrderByOrderIdAscIdAsc(anyCollection())).thenReturn(List.of());
        lenient().when(historyRepository.findByOrderIdInOrderByOrderIdAscChangedAtAscIdAsc(anyCollection())).thenReturn(List.of());
        lenient().when(orderReadRepository.findOrderMoneyByOrderIds(anyCollection())).thenReturn(Map.of());
        lenient().when(orderReadRepository.findUserFullNamesByIds(anyCollection())).thenReturn(Map.of(10L, "Khách A", 99L, "Admin"));
        lenient().when(orderReadRepository.findProductIdsByVariantIds(anyCollection())).thenReturn(Map.of(100L, 1L, 101L, 1L));
        lenient().when(reviewRepository.findByOrderItemIdIn(anyCollection())).thenReturn(List.of());
    }

    @Test
    void getOrderDetailBlocksNonOwnerCustomer() {
        Order order = codOrder(1L, OrderStatus.PENDING);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.getOrderDetail(1L, OTHER_CUSTOMER))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException app = (AppException) ex;
                assertThat(app.errorCode().status()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(app.errorCode()).isEqualTo(OrderErrorCode.ORDER_ACCESS_DENIED);
            });
    }

    @Test
    void confirmCodOrderChecksStockAndTransitionsToConfirmed() {
        Order order = codOrder(1L, OrderStatus.PENDING);
        OrderItem item = orderItem(1001L, 1L, 100L, "A32", 1, 17_900_000L);
        when(orderRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(order));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(1L)).thenReturn(List.of(item));

        OrderResponse res = orderService.confirmCodOrder(1L, ADMIN);

        assertThat(res.status()).isEqualTo(OrderStatus.CONFIRMED);
        verify(inventoryPort).requireStock(Map.of(100L, 1));
        ArgumentCaptor<OrderStatusHistory> histCaptor = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(historyRepository).saveAndFlush(histCaptor.capture());
        assertThat(histCaptor.getValue().getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(histCaptor.getValue().getActorId()).isEqualTo(99L);
    }

    @Test
    void confirmCodOrderRejectsQrOrder() {
        Order order = qrOrder(2L, OrderStatus.PENDING, PaymentStatus.UNPAID);
        when(orderRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.confirmCodOrder(2L, ADMIN))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException app = (AppException) ex;
                assertThat(app.errorCode()).isEqualTo(OrderErrorCode.COD_CONFIRM_ONLY);
                assertThat(app.errorCode().status()).isEqualTo(HttpStatus.BAD_REQUEST);
            });
        verifyNoInteractions(inventoryPort);
    }

    @Test
    void confirmCodOrderDoesNotUpdateOrderWhenStockUnavailable() {
        Order order = codOrder(1L, OrderStatus.PENDING);
        OrderItem item = orderItem(1001L, 1L, 100L, "A32", 1, 17_900_000L);
        when(orderRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(order));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(1L)).thenReturn(List.of(item));
        doThrow(InventoryErrorCode.STOCK_UNAVAILABLE.forField("A32", "Cần 1, còn bán 0."))
            .when(inventoryPort).requireStock(anyMap());

        assertThatThrownBy(() -> orderService.confirmCodOrder(1L, ADMIN))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(InventoryErrorCode.STOCK_UNAVAILABLE));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        verify(orderRepository, never()).saveAndFlush(any());
        verify(historyRepository, never()).saveAndFlush(any());
    }

    @Test
    void customerCancelsOwnPendingCodOrderWithDefaultReason() {
        Order order = codOrder(1L, OrderStatus.PENDING);
        OrderItem item = orderItem(1001L, 1L, 100L, "A32", 1, 17_900_000L);
        when(orderRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(order));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(1L)).thenReturn(List.of(item));

        OrderResponse res = orderService.cancelOrder(1L, CUSTOMER, "   ");

        assertThat(res.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(res.cancelReason()).isEqualTo("Khách hàng tự hủy trước xác nhận");
        verify(inventoryPort).lockVariantsAscending(List.of(100L));
        verifyNoInteractions(refundPort);
    }

    @Test
    void customerCannotCancelOtherCustomerOrderOrConfirmedOrder() {
        Order pending = codOrder(1L, OrderStatus.PENDING);
        when(orderRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pending));
        assertThatThrownBy(() -> orderService.cancelOrder(1L, OTHER_CUSTOMER, "Hủy hộ"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.ORDER_ACCESS_DENIED));

        Order confirmed = codOrder(2L, OrderStatus.CONFIRMED);
        when(orderRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(confirmed));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(2L)).thenReturn(List.of());
        assertThatThrownBy(() -> orderService.cancelOrder(2L, CUSTOMER, "Đổi ý"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.ORDER_CANCEL_FORBIDDEN));
    }

    @Test
    void customerCannotCancelQrOrderAfterReportOrAfterPayByOrUnderReview() {
        Order reported = qrOrder(10L, OrderStatus.PENDING, PaymentStatus.PENDING_VERIFICATION);
        reported.setReportedAt(NOW.minusSeconds(60));
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(reported));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(10L)).thenReturn(List.of());
        assertThatThrownBy(() -> orderService.cancelOrder(10L, CUSTOMER, "Hủy"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.QR_REPORTED));

        Order reviewRequired = qrOrder(11L, OrderStatus.PENDING, PaymentStatus.REVIEW_REQUIRED);
        when(orderRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(reviewRequired));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(11L)).thenReturn(List.of());
        assertThatThrownBy(() -> orderService.cancelOrder(11L, CUSTOMER, "Hủy"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.QR_UNDER_REVIEW));

        Order afterPayBy = qrOrder(12L, OrderStatus.PENDING, PaymentStatus.UNPAID);
        when(orderRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(afterPayBy));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(12L)).thenReturn(List.of());
        when(orderClock.now()).thenReturn(PAY_BY);
        assertThatThrownBy(() -> orderService.cancelOrder(12L, CUSTOMER, "Hủy"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(PaymentErrorCode.QR_PAYBY_EXPIRED));
    }

    @Test
    void adminCancelConfirmedQrOrderRequiresReasonAndFlagsPendingRefund() {
        Order qrConfirmed = qrOrder(20L, OrderStatus.CONFIRMED, PaymentStatus.PAID);
        qrConfirmed.setPaidAt(NOW.minusSeconds(120));
        OrderItem item = orderItem(2001L, 20L, 100L, "A32", 1, 17_900_000L);
        when(orderRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(qrConfirmed));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(20L)).thenReturn(List.of(item));

        assertThatThrownBy(() -> orderService.cancelOrder(20L, ADMIN, " "))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(InventoryErrorCode.REASON_REQUIRED));

        when(refundPort.markOrderTransactionsPendingRefund(eq(20L), any())).thenReturn(1);
        OrderResponse res = orderService.cancelOrder(20L, ADMIN, "Khách yêu cầu hủy trước giao");

        assertThat(res.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(res.paymentStatus()).isEqualTo(PaymentStatus.PAID);
        verify(refundPort).markOrderTransactionsPendingRefund(eq(20L), any());
    }

    @Test
    void repeatCancelOnCancelledOrderReturnsConflict() {
        Order cancelled = codOrder(5L, OrderStatus.CANCELLED);
        cancelled.setCancelReason("Đã hủy");
        when(orderRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(cancelled));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(5L)).thenReturn(List.of());

        assertThatThrownBy(() -> orderService.cancelOrder(5L, ADMIN, "Hủy lần 2"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException app = (AppException) ex;
                assertThat(app.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(app.errorCode()).isEqualTo(OrderErrorCode.ORDER_ALREADY_CANCELLED);
            });
    }

    @Test
    void shipOrderBlocksUnpaidQrAndExportsConfirmedCod() {
        Order unpaidQr = qrOrder(30L, OrderStatus.CONFIRMED, PaymentStatus.UNPAID);
        OrderItem item = orderItem(3001L, 30L, 100L, "A32", 1, 17_900_000L);
        when(orderRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(unpaidQr));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(30L)).thenReturn(List.of(item));

        assertThatThrownBy(() -> orderService.shipOrder(30L, ADMIN, "VN-123"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.QR_UNPAID));
        verify(inventoryPort, never()).exportForOrder(anyLong(), anyMap(), anyLong(), any());

        Order codConfirmed = codOrder(31L, OrderStatus.CONFIRMED);
        OrderItem codItem = orderItem(3101L, 31L, 100L, "A32", 1, 17_900_000L);
        when(orderRepository.findByIdForUpdate(31L)).thenReturn(Optional.of(codConfirmed));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(31L)).thenReturn(List.of(codItem));

        OrderResponse shipped = orderService.shipOrder(31L, ADMIN, "  VN-DH31  ");
        assertThat(shipped.status()).isEqualTo(OrderStatus.SHIPPING);
        assertThat(shipped.shippingTrackingCode()).isEqualTo("VN-DH31");
        verify(inventoryPort).exportForOrder(eq(31L), eq(Map.of(100L, 1)), eq(99L), any());
    }

    @Test
    void deliverOrderCollectsCodOnceAndPreservesQrPaidAt() {
        Order codShipping = codOrder(40L, OrderStatus.SHIPPING);
        when(orderRepository.findByIdForUpdate(40L)).thenReturn(Optional.of(codShipping));

        OrderResponse codDelivered = orderService.deliverOrder(40L, ADMIN);
        assertThat(codDelivered.status()).isEqualTo(OrderStatus.DELIVERED);
        assertThat(codDelivered.paymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(codDelivered.deliveredAt()).isEqualTo(NOW);
        assertThat(codDelivered.paidAt()).isEqualTo(NOW);

        Instant earlierPaidAt = Instant.parse("2026-12-26T02:00:00Z");
        Order qrShipping = qrOrder(41L, OrderStatus.SHIPPING, PaymentStatus.PAID);
        qrShipping.setPaidAt(earlierPaidAt);
        when(orderRepository.findByIdForUpdate(41L)).thenReturn(Optional.of(qrShipping));

        OrderResponse qrDelivered = orderService.deliverOrder(41L, ADMIN);
        assertThat(qrDelivered.status()).isEqualTo(OrderStatus.DELIVERED);
        assertThat(qrDelivered.paymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(qrDelivered.deliveredAt()).isEqualTo(NOW);
        assertThat(qrDelivered.paidAt()).isEqualTo(earlierPaidAt);
    }

    @Test
    void markReturningRequiresReasonAndPreservesUnpaidCod() {
        assertThatThrownBy(() -> orderService.markOrderReturning(50L, ADMIN, " "))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(InventoryErrorCode.REASON_REQUIRED));

        Order shipping = codOrder(50L, OrderStatus.SHIPPING);
        when(orderRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(shipping));

        OrderResponse returning = orderService.markOrderReturning(50L, ADMIN, "Khách từ chối nhận");
        assertThat(returning.status()).isEqualTo(OrderStatus.RETURNING);
        assertThat(returning.paymentStatus()).isEqualTo(PaymentStatus.UNPAID);
        assertThat(returning.deliveredAt()).isNull();
    }

    @Test
    void customerCancellableFlagMatchesQrPayByReviewRequiredAndCodLifecycle() {
        Order codPending = codOrder(70L, OrderStatus.PENDING);
        when(orderRepository.findById(70L)).thenReturn(Optional.of(codPending));
        assertThat(orderService.getOrderDetail(70L, CUSTOMER).customerCancellable()).isTrue();

        Order codConfirmed = codOrder(71L, OrderStatus.CONFIRMED);
        when(orderRepository.findById(71L)).thenReturn(Optional.of(codConfirmed));
        assertThat(orderService.getOrderDetail(71L, CUSTOMER).customerCancellable()).isFalse();

        Order qrBeforePayBy = qrOrder(72L, OrderStatus.PENDING, PaymentStatus.UNPAID);
        when(orderRepository.findById(72L)).thenReturn(Optional.of(qrBeforePayBy));
        when(orderClock.now()).thenReturn(PAY_BY.minusSeconds(1));
        assertThat(orderService.getOrderDetail(72L, CUSTOMER).customerCancellable()).isTrue();

        when(orderClock.now()).thenReturn(PAY_BY);
        assertThat(orderService.getOrderDetail(72L, CUSTOMER).customerCancellable()).isFalse();

        when(orderClock.now()).thenReturn(PAY_BY.plusSeconds(300));
        assertThat(orderService.getOrderDetail(72L, CUSTOMER).customerCancellable()).isFalse();

        Order qrReviewRequiredNoReport = qrOrder(73L, OrderStatus.PENDING, PaymentStatus.REVIEW_REQUIRED);
        qrReviewRequiredNoReport.setReportedAt(null);
        when(orderRepository.findById(73L)).thenReturn(Optional.of(qrReviewRequiredNoReport));
        when(orderClock.now()).thenReturn(PAY_BY.minusSeconds(60));
        assertThat(orderService.getOrderDetail(73L, CUSTOMER).customerCancellable()).isFalse();
    }

    @Test
    void completeReturnValidatesExactQuantitiesDamagedReasonAndFlagsQrRefund() {
        Order qrReturning = qrOrder(60L, OrderStatus.RETURNING, PaymentStatus.PAID);
        OrderItem a16 = orderItem(6001L, 60L, 100L, "A16", 1, 16_900_000L);
        OrderItem a32 = orderItem(6002L, 60L, 101L, "A32", 1, 17_900_000L);
        when(orderRepository.findByIdForUpdate(60L)).thenReturn(Optional.of(qrReturning));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(60L)).thenReturn(List.of(a16, a32));

        // Thiếu 1 SKU
        assertThatThrownBy(() -> orderService.completeOrderReturn(60L, ADMIN, List.of(
            new CompleteReturnLineRequest(100L, 1, 0, null)
        ))).isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.RETURN_ITEMS_MISMATCH));

        // Chưa nhận đủ số lượng (A32: 0+0 != 1) -> giữ RETURNING
        assertThatThrownBy(() -> orderService.completeOrderReturn(60L, ADMIN, List.of(
            new CompleteReturnLineRequest(100L, 1, 0, null),
            new CompleteReturnLineRequest(101L, 0, 0, null)
        ))).isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.RETURN_QTY_MISMATCH));

        // Có máy lỗi nhưng thiếu lý do
        assertThatThrownBy(() -> orderService.completeOrderReturn(60L, ADMIN, List.of(
            new CompleteReturnLineRequest(100L, 1, 0, null),
            new CompleteReturnLineRequest(101L, 0, 1, "  ")
        ))).isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(InventoryErrorCode.REASON_REQUIRED));

        // Đủ máy: 1 A16 đạt, 1 A32 lỗi có biên bản
        when(refundPort.markOrderTransactionsPendingRefund(eq(60L), any())).thenReturn(1);
        OrderResponse returned = orderService.completeOrderReturn(60L, ADMIN, List.of(
            new CompleteReturnLineRequest(100L, 1, 0, null),
            new CompleteReturnLineRequest(101L, 0, 1, "Móp góc trái khi vận chuyển")
        ));

        assertThat(returned.status()).isEqualTo(OrderStatus.RETURNED);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ReturnStockLineCommand>> linesCaptor = ArgumentCaptor.forClass(List.class);
        verify(inventoryPort).returnForOrder(eq(60L), linesCaptor.capture(), eq(99L));
        assertThat(linesCaptor.getValue()).hasSize(2);
        assertThat(linesCaptor.getValue().get(0).goodQty()).isEqualTo(1);
        assertThat(linesCaptor.getValue().get(1).damagedQty()).isEqualTo(1);
        assertThat(linesCaptor.getValue().get(1).reason()).isEqualTo("Móp góc trái khi vận chuyển");
        verify(refundPort).markOrderTransactionsPendingRefund(eq(60L), any());
    }

    private static Order codOrder(Long id, OrderStatus status) {
        Order o = new Order();
        o.setId(id);
        o.setOrderCode("DH" + id);
        o.setUserId(CUSTOMER.id());
        o.setRequestKey(UUID.randomUUID());
        o.setCreatedAt(NOW.minusSeconds(600));
        o.setRecipient("Khách A");
        o.setPhone("0901234567");
        o.setShippingAddress("TP.HCM");
        o.setPaymentMethod(PaymentMethod.COD);
        o.setStatus(status);
        o.setPaymentStatus(status == OrderStatus.DELIVERED ? PaymentStatus.PAID : PaymentStatus.UNPAID);
        o.setSubtotal(17_900_000L);
        o.setDiscount(0L);
        o.setShippingFee(0L);
        return o;
    }

    private static Order qrOrder(Long id, OrderStatus status, PaymentStatus paymentStatus) {
        Order o = codOrder(id, status);
        o.setPaymentMethod(PaymentMethod.QR);
        o.setPaymentStatus(paymentStatus);
        o.setTransferCode("LT" + id);
        o.setCreatedAt(PAY_BY.minusSeconds(15 * 60));
        o.setPayBy(PAY_BY);
        o.setHoldUntil(HOLD_UNTIL);
        return o;
    }

    private static OrderItem orderItem(Long id, Long orderId, Long variantId, String sku, int qty, long unitPrice) {
        OrderItem item = new OrderItem();
        item.setId(id);
        item.setOrderId(orderId);
        item.setVariantId(variantId);
        item.setProductName("Laptop A15");
        item.setSku(sku);
        item.setConfiguration("i5 / 32GB / 512GB");
        item.setWarrantyMonths(12);
        item.setUnitPrice(unitPrice);
        item.setQuantity(qty);
        return item;
    }
}
