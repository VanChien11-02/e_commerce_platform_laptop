package com.laptopstore.order;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.config.AccountClosureChecksAdapter;
import com.laptopstore.order.dto.WarrantyItemResponse;
import com.laptopstore.order.entity.Order;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.OrderStatusHistory;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.entity.PaymentStatus;
import com.laptopstore.order.exception.OrderErrorCode;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.repository.OrderReadRepository;
import com.laptopstore.order.repository.OrderRepository;
import com.laptopstore.order.repository.OrderStatusHistoryRepository;
import com.laptopstore.order.service.OrderAccountClosureQuery;
import com.laptopstore.order.service.OrderPaymentFacade;
import com.laptopstore.order.service.OrderWarrantyService;
import com.laptopstore.payment.exception.PaymentErrorCode;
import com.laptopstore.user.exception.UserErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderPaymentFacadeAndClosureTest {

    private static final Instant CREATED = Instant.parse("2026-12-26T03:00:00Z");
    private static final Instant PAY_BY = Instant.parse("2026-12-26T03:15:00Z");
    private static final Instant HOLD_UNTIL = Instant.parse("2026-12-26T03:30:00Z");

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderStatusHistoryRepository historyRepository;

    @Mock
    private OrderReadRepository orderReadRepository;

    @Mock
    private OrderClock orderClock;

    private OrderPaymentFacade paymentFacade;
    private OrderAccountClosureQuery closureQuery;
    private OrderWarrantyService warrantyService;

    @BeforeEach
    void setUp() {
        paymentFacade = new OrderPaymentFacade(orderRepository, historyRepository, orderReadRepository);
        closureQuery = new OrderAccountClosureQuery(orderRepository);
        warrantyService = new OrderWarrantyService(orderRepository, orderReadRepository, orderClock);
        lenient().when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(historyRepository.saveAndFlush(any(OrderStatusHistory.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void markReportedEnforcesPayByWindowAndUpdatesStatus() {
        Order order = pendingQrOrder(10L);
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(order));

        // Quá hạn payBy -> từ chối
        assertThatThrownBy(() -> paymentFacade.markReported(10L, PAY_BY))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(PaymentErrorCode.QR_PAYBY_EXPIRED));

        // Trong hạn -> ghi nhận lần đầu
        Instant reportAt = CREATED.plusSeconds(300);
        paymentFacade.markReported(10L, reportAt);
        assertThat(order.getReportedAt()).isEqualTo(reportAt);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING_VERIFICATION);

        // Gọi lại lần 2 khi đã báo -> 400 INVALID_QR_STATE
        assertThatThrownBy(() -> paymentFacade.markReported(10L, reportAt.plusSeconds(10)))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(PaymentErrorCode.INVALID_QR_STATE));
    }

    @Test
    void confirmQrOrderPaidWritesOrderAndConfirmedHistory() {
        Order order = pendingQrOrder(11L);
        when(orderRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(order));

        Instant paidAt = CREATED.plusSeconds(720);
        paymentFacade.confirmQrOrderPaid(11L, paidAt, 99L, "Đối chiếu đủ tiền BANK01");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(order.getPaidAt()).isEqualTo(paidAt);

        ArgumentCaptor<OrderStatusHistory> captor = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(historyRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(captor.getValue().getActorId()).isEqualTo(99L);
    }

    @Test
    void expireQrOrderAllowsNullActorIdForSchedulerAndWritesExpiredHistory() {
        Order order = pendingQrOrder(12L);
        when(orderRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(order));

        paymentFacade.expireQrOrder(12L, HOLD_UNTIL, null, null);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(order.getCancelReason()).isEqualTo("Hết hạn giữ hàng QR (30 phút)");

        ArgumentCaptor<OrderStatusHistory> captor = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(historyRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(captor.getValue().getActorId()).isNull();
    }

    @Test
    void accountClosureQueryImplementsOrderReaderAndWorksWithAdapter() {
        assertThat(closureQuery).isInstanceOf(AccountClosureChecksAdapter.OrderReader.class);
        assertThatThrownBy(() -> closureQuery.hasPendingOrders(null))
            .isInstanceOf(IllegalArgumentException.class);

        when(orderRepository.existsByUserIdAndStatusIn(10L, Set.of(
            OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.SHIPPING, OrderStatus.RETURNING
        ))).thenReturn(true, false);

        var adapterWithRefundReader = new AccountClosureChecksAdapter(Optional.of(closureQuery), Optional.of(id -> false));
        assertThatThrownBy(() -> adapterWithRefundReader.requireClear(10L))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(UserErrorCode.USER_HAS_PENDING_ORDERS));

        adapterWithRefundReader.requireClear(10L);

        var adapterMissingRefundReader = new AccountClosureChecksAdapter(Optional.of(closureQuery), Optional.empty());
        assertThatThrownBy(() -> adapterMissingRefundReader.requireClear(10L))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(UserErrorCode.ACCOUNT_CHECK_UNAVAILABLE));
    }

    @Test
    void warrantyServiceComputesActiveBoundaryInVnDateAndEnforcesOwner() {
        Order order = new Order();
        order.setId(50L);
        order.setUserId(10L);
        when(orderRepository.findById(50L)).thenReturn(Optional.of(order));

        OrderActor owner = new OrderActor(10L, "a@test.vn", "Khách A", "CUSTOMER");
        OrderActor stranger = new OrderActor(11L, "b@test.vn", "Khách B", "CUSTOMER");

        assertThatThrownBy(() -> warrantyService.listWarrantiesForOrder(50L, stranger))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.ORDER_ACCESS_DENIED));

        OrderReadRepository.WarrantyRow row = new OrderReadRepository.WarrantyRow(
            501L, 50L, "DH50", 10L, 100L, "A32", "Mẫu A15", "i5 / 32 / 512", 1, 12,
            LocalDate.of(2026, 3, 15), LocalDate.of(2027, 3, 15)
        );
        when(orderReadRepository.findWarrantiesByOrderId(50L)).thenReturn(List.of(row));

        // Đúng ngày hết hạn 15/03/2027 23:00 giờ VN (16:00 UTC) -> vẫn còn hiệu lực
        when(orderClock.now()).thenReturn(Instant.parse("2027-03-15T16:00:00Z"));
        List<WarrantyItemResponse> onLastDay = warrantyService.listWarrantiesForOrder(50L, owner);
        assertThat(onLastDay).hasSize(1);
        assertThat(onLastDay.getFirst().active()).isTrue();

        // Sang ngày 16/03/2027 00:05 giờ VN (15/03 17:05 UTC) -> đã hết hạn
        when(orderClock.now()).thenReturn(Instant.parse("2027-03-15T17:05:00Z"));
        List<WarrantyItemResponse> dayAfter = warrantyService.listWarrantiesForOrder(50L, owner);
        assertThat(dayAfter.getFirst().active()).isFalse();
    }

    private static Order pendingQrOrder(Long id) {
        Order o = new Order();
        o.setId(id);
        o.setOrderCode("DH" + id);
        o.setUserId(10L);
        o.setPaymentMethod(PaymentMethod.QR);
        o.setStatus(OrderStatus.PENDING);
        o.setPaymentStatus(PaymentStatus.UNPAID);
        o.setTransferCode("LT" + id);
        o.setCreatedAt(CREATED);
        o.setPayBy(PAY_BY);
        o.setHoldUntil(HOLD_UNTIL);
        o.setSubtotal(17_600_000L);
        return o;
    }
}
