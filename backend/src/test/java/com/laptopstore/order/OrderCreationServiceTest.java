package com.laptopstore.order;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.entity.Order;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.OrderStatusHistory;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.exception.OrderErrorCode;
import com.laptopstore.order.port.CreateOrderCommand;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.repository.OrderItemRepository;
import com.laptopstore.order.repository.OrderReadRepository;
import com.laptopstore.order.repository.OrderRepository;
import com.laptopstore.order.repository.OrderStatusHistoryRepository;
import com.laptopstore.order.service.OrderCreationService;
import com.laptopstore.order.service.OrderResponseAssembler;
import com.laptopstore.payment.exception.PaymentErrorCode;
import com.laptopstore.review.repository.ReviewRepository;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.dto.response.UserProfile;
import com.laptopstore.user.entity.UserRole;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderCreationServiceTest {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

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
    private UserAccountApi userAccountApi;

    @Mock
    private OrderClock orderClock;

    private OrderCreationService creationService;

    @BeforeEach
    void setUp() {
        OrderResponseAssembler assembler = new OrderResponseAssembler(
            orderItemRepository,
            historyRepository,
            orderReadRepository,
            reviewRepository,
            orderClock
        );
        creationService = new OrderCreationService(
            orderRepository,
            orderItemRepository,
            historyRepository,
            userAccountApi,
            orderClock,
            assembler
        );
        lenient().when(userAccountApi.lockForSession(10L)).thenReturn(Optional.of(
            new UserProfile(10L, "buyer@test.vn", "Khách A", "0901234567", "TP.HCM", UserRole.CUSTOMER,
                vnInstant(2026, 12, 26, 8, 0, 0))
        ));
        lenient().when(orderClock.now()).thenReturn(vnInstant(2026, 12, 26, 10, 0, 0));
        lenient().when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(500L);
            return o;
        });
        lenient().when(orderItemRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(historyRepository.saveAndFlush(any(OrderStatusHistory.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(orderItemRepository.findByOrderIdInOrderByOrderIdAscIdAsc(anyCollection())).thenReturn(List.of());
        lenient().when(historyRepository.findByOrderIdInOrderByOrderIdAscChangedAtAscIdAsc(anyCollection())).thenReturn(List.of());
        lenient().when(orderReadRepository.findOrderMoneyByOrderIds(anyCollection())).thenReturn(Map.of());
        lenient().when(orderReadRepository.findUserFullNamesByIds(anyCollection())).thenReturn(Map.of());
        lenient().when(orderReadRepository.findProductIdsByVariantIds(anyCollection())).thenReturn(Map.of());
        lenient().when(reviewRepository.findByOrderItemIdIn(anyCollection())).thenReturn(List.of());
    }

    @Test
    void locksBuyerBeforeCheckingRequestKeyAndReturnsExistingOrder() {
        UUID key = UUID.randomUUID();
        Order existing = new Order();
        existing.setId(77L);
        existing.setOrderCode("DH77");
        existing.setUserId(10L);
        existing.setRequestKey(key);
        existing.setCreatedAt(vnInstant(2026, 12, 26, 10, 0, 0));
        existing.setRecipient("Khách A");
        existing.setPhone("0901234567");
        existing.setShippingAddress("TP.HCM");
        existing.setPaymentMethod(PaymentMethod.COD);
        existing.setStatus(OrderStatus.PENDING);
        existing.setSubtotal(17_900_000L);
        existing.setDiscount(0L);
        existing.setShippingFee(0L);

        when(orderRepository.findByUserIdAndRequestKey(10L, key)).thenReturn(Optional.of(existing));

        Optional<OrderResponse> prechecked = creationService.lockBuyerAndFindExistingOrder(10L, key);
        assertThat(prechecked).isPresent();
        assertThat(prechecked.get().id()).isEqualTo(77L);

        CreateOrderCommand cmd = new CreateOrderCommand(
            10L, key, "DHNEW", "Khách A", "0901234567", "TP.HCM",
            PaymentMethod.COD, null, null, 0L, 0L, null, null, null, null,
            List.of(new CreateOrderCommand.ItemSnapshot(1L, "A15", "A32", "i5 / 32 / 512", 12, 17_900_000L, 1))
        );

        OrderResponse response = creationService.createOrder(cmd);
        assertThat(response.id()).isEqualTo(77L);
        assertThat(response.orderCode()).isEqualTo("DH77");
        verify(orderRepository, never()).saveAndFlush(any());

        InOrder order = inOrder(userAccountApi, orderRepository);
        order.verify(userAccountApi).lockForSession(10L);
        order.verify(orderRepository).findByUserIdAndRequestKey(10L, key);
    }

    @Test
    void rejectsOrderCreationWhenBuyerAccountUnavailable() {
        UUID key = UUID.randomUUID();
        when(userAccountApi.lockForSession(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> creationService.lockBuyerAndFindExistingOrder(99L, key))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.BUYER_ACCOUNT_UNAVAILABLE));
    }

    @Test
    void createsCodOrderWithVoucherSnapshotAndInitialHistory() {
        UUID key = UUID.randomUUID();
        when(orderRepository.findByUserIdAndRequestKey(10L, key)).thenReturn(Optional.empty());
        when(orderRepository.existsByOrderCode("DH1041")).thenReturn(false);

        CreateOrderCommand cmd = new CreateOrderCommand(
            10L, key, "dh1041", "Khách A", "0901234567", "123 Lê Lợi, Q.1",
            PaymentMethod.COD, 3L, "LAP300", 300_000L, 0L, null, null, null, null,
            List.of(new CreateOrderCommand.ItemSnapshot(100L, "Mẫu A15", "a32", "i5 / 32GB / 512GB", 12, 17_900_000L, 1))
        );

        OrderResponse res = creationService.createOrder(cmd);

        assertThat(res.orderCode()).isEqualTo("DH1041");
        assertThat(res.subtotal()).isEqualTo(17_900_000L);
        assertThat(res.discountAmount()).isEqualTo(300_000L);
        assertThat(res.totalDue()).isEqualTo(17_600_000L);
        verify(orderItemRepository).saveAllAndFlush(anyList());
        verify(historyRepository).saveAndFlush(any(OrderStatusHistory.class));
    }

    @Test
    void rejectsQrOrderOutsideBusinessHoursAndAcceptsInsideWindow() {
        UUID key = UUID.randomUUID();
        when(orderRepository.findByUserIdAndRequestKey(10L, key)).thenReturn(Optional.empty());

        Instant beforeOpen = vnInstant(2026, 12, 26, 7, 59, 59);
        assertThatThrownBy(() -> creationService.createOrder(qrCommand(key, beforeOpen)))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(PaymentErrorCode.QR_OUTSIDE_HOURS));

        Instant atClose = vnInstant(2026, 12, 26, 20, 30, 0);
        assertThatThrownBy(() -> creationService.createOrder(qrCommand(key, atClose)))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(PaymentErrorCode.QR_OUTSIDE_HOURS));

        Instant lastValidSecond = vnInstant(2026, 12, 26, 20, 29, 59);
        OrderResponse ok = creationService.createOrder(qrCommand(key, lastValidSecond));
        assertThat(ok.paymentMethod()).isEqualTo(PaymentMethod.QR);
        assertThat(ok.transferCode()).isEqualTo("LT1042");
        assertThat(ok.payBy()).isEqualTo(lastValidSecond.plus(Duration.ofMinutes(15)));
        assertThat(ok.holdUntil()).isEqualTo(lastValidSecond.plus(Duration.ofMinutes(30)));
    }

    @Test
    void rejectsDuplicateSkuAndInvalidVoucherSnapshot() {
        UUID key = UUID.randomUUID();
        when(orderRepository.findByUserIdAndRequestKey(10L, key)).thenReturn(Optional.empty());

        CreateOrderCommand dupSku = new CreateOrderCommand(
            10L, key, null, "Khách A", "0901234567", "TP.HCM",
            PaymentMethod.COD, null, null, 0L, 0L, null, null, null, null,
            List.of(
                new CreateOrderCommand.ItemSnapshot(100L, "A15", "A32", "i5 / 32 / 512", 12, 17_900_000L, 1),
                new CreateOrderCommand.ItemSnapshot(100L, "A15", "A32", "i5 / 32 / 512", 12, 17_900_000L, 1)
            )
        );
        assertThatThrownBy(() -> creationService.createOrder(dupSku))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.DUPLICATE_ORDER_SKU));

        CreateOrderCommand badVoucher = new CreateOrderCommand(
            10L, key, null, "Khách A", "0901234567", "TP.HCM",
            PaymentMethod.COD, 1L, "FREE", 17_900_000L, 0L, null, null, null, null,
            List.of(new CreateOrderCommand.ItemSnapshot(100L, "A15", "A32", "i5 / 32 / 512", 12, 17_900_000L, 1))
        );
        assertThatThrownBy(() -> creationService.createOrder(badVoucher))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.INVALID_VOUCHER_SNAPSHOT));
    }

    @Test
    void mapsDuplicateTransferCodeConstraintToConflictAndRethrowsUnknownConstraint() {
        UUID key = UUID.randomUUID();
        when(orderRepository.findByUserIdAndRequestKey(10L, key)).thenReturn(Optional.empty());
        Instant validTime = vnInstant(2026, 12, 26, 10, 0, 0);

        DataIntegrityViolationException dupTransfer = new DataIntegrityViolationException(
            "duplicate transfer_code",
            new ConstraintViolationException("dup", new SQLException("dup", "23505"), "orders_transfer_code_key")
        );
        when(orderRepository.saveAndFlush(any(Order.class))).thenThrow(dupTransfer);

        assertThatThrownBy(() -> creationService.createOrder(qrCommand(key, validTime)))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException app = (AppException) ex;
                assertThat(app.errorCode()).isEqualTo(PaymentErrorCode.TRANSFER_CODE_CONFLICT);
                assertThat(app.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
            });

        DataIntegrityViolationException unknown = new DataIntegrityViolationException(
            "other constraint",
            new ConstraintViolationException("other", new SQLException("other", "23505"), "orders_unknown_key")
        );
        when(orderRepository.saveAndFlush(any(Order.class))).thenThrow(unknown);

        assertThatThrownBy(() -> creationService.createOrder(qrCommand(key, validTime)))
            .isSameAs(unknown);
    }

    private static CreateOrderCommand qrCommand(UUID key, Instant createdAt) {
        return new CreateOrderCommand(
            10L, key, "DH1042", "Khách A", "0901234567", "TP.HCM",
            PaymentMethod.QR, null, null, 0L, 0L,
            "LT1042", createdAt, createdAt.plus(Duration.ofMinutes(15)), createdAt.plus(Duration.ofMinutes(30)),
            List.of(new CreateOrderCommand.ItemSnapshot(100L, "A15", "A32", "i5 / 32 / 512", 12, 17_900_000L, 1))
        );
    }

    private static Instant vnInstant(int year, int month, int day, int hour, int minute, int second) {
        return LocalDateTime.of(year, month, day, hour, minute, second).atZone(VN_ZONE).toInstant();
    }
}
