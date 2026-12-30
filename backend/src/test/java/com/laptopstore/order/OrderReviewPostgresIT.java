package com.laptopstore.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.IntegrationDatabase;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.config.OrderInventoryAdapter;
import com.laptopstore.inventory.exception.InventoryErrorCode;
import com.laptopstore.order.dto.CompleteReturnLineRequest;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.dto.WarrantyItemResponse;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.entity.PaymentStatus;
import com.laptopstore.order.exception.OrderErrorCode;
import com.laptopstore.order.port.CreateOrderCommand;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.port.OrderInventoryPort;
import com.laptopstore.order.port.OrderRefundPort;
import com.laptopstore.order.repository.JdbcOrderInventoryAdapter;
import com.laptopstore.order.repository.JdbcOrderRefundAdapter;
import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.service.OrderAccountClosureQuery;
import com.laptopstore.order.service.OrderCreationService;
import com.laptopstore.order.service.OrderPaymentFacade;
import com.laptopstore.order.service.OrderService;
import com.laptopstore.order.service.OrderWarrantyService;
import com.laptopstore.payment.exception.PaymentErrorCode;
import com.laptopstore.review.dto.CreateReviewRequest;
import com.laptopstore.review.dto.ReviewResponse;
import com.laptopstore.review.exception.ReviewErrorCode;
import com.laptopstore.review.service.ReviewService;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("it")
@Import(OrderReviewPostgresIT.ControllableClockConfig.class)
class OrderReviewPostgresIT extends IntegrationDatabase {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String CSRF_COOKIE = "XSRF-TOKEN";
    private static final String CSRF_HEADER = "X-XSRF-TOKEN";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager txManager;

    @Autowired
    private ControllableOrderClock clock;

    @Autowired
    private OrderCreationService orderCreationService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderWarrantyService warrantyService;

    @Autowired
    private OrderPaymentFacade paymentFacade;

    @Autowired
    private OrderAccountClosureQuery closureQuery;

    @Autowired
    private OrderInventoryPort inventoryPort;

    @Autowired
    private OrderRefundPort refundPort;

    @Autowired
    private ReviewService reviewService;

    private Fixture fixture;

    @TestConfiguration
    static class ControllableClockConfig {
        @Bean
        @Primary
        ControllableOrderClock controllableOrderClock() {
            return new ControllableOrderClock();
        }
    }

    static class ControllableOrderClock implements OrderClock {
        private final AtomicReference<Instant> current = new AtomicReference<>(
            LocalDateTime.of(2026, 3, 15, 10, 0, 0).atZone(VN_ZONE).toInstant()
        );

        void set(Instant instant) {
            current.set(instant);
        }

        @Override
        public Instant now() {
            return current.get();
        }
    }

    @BeforeEach
    void setUp() {
        clock.set(LocalDateTime.of(2026, 3, 15, 10, 0, 0).atZone(VN_ZONE).toInstant());
        fixture = createIsolatedFixture();
    }

    @AfterEach
    void tearDown() {
        if (fixture != null) {
            cleanupFixture(fixture);
        }
    }

    @Test
    void wiresRealInventoryAndRefundAdaptersInsteadOfJdbcFallbacks() {
        assertThat(inventoryPort)
            .isInstanceOf(OrderInventoryAdapter.class)
            .isNotInstanceOf(JdbcOrderInventoryAdapter.class);
        assertThat(refundPort).isNotInstanceOf(JdbcOrderRefundAdapter.class);
    }

    @Test
    void ca03CustomerCancelsOwnPendingCodAndCannotCancelOtherCustomerOrder() {
        OrderResponse order = createCodOrder(fixture.buyerA(), List.of(
            new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1)
        ));

        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(1L);

        assertThatThrownBy(() -> orderService.cancelOrder(order.id(), fixture.buyerB(), "Hủy hộ"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException app = (AppException) ex;
                assertThat(app.errorCode().status()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(app.errorCode()).isEqualTo(OrderErrorCode.ORDER_ACCESS_DENIED);
            });

        OrderResponse cancelled = orderService.cancelOrder(order.id(), fixture.buyerA(), "Đổi ý");
        assertThat(cancelled.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(1L);
        assertThat(closureQuery.hasPendingOrders(fixture.buyerA().id())).isFalse();
    }

    @Test
    void ca04ConcurrentConfirmCodCompetingForLastA32AllowsStrictlyOneWinner() throws Exception {
        OrderResponse order1 = createCodOrder(fixture.buyerA(), List.of(
            new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1)
        ));
        OrderResponse order2 = createCodOrder(fixture.buyerB(), List.of(
            new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1)
        ));

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> f1 = pool.submit(() -> runConcurrentConfirm(order1.id(), ready, start));
            Future<String> f2 = pool.submit(() -> runConcurrentConfirm(order2.id(), ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<String> outcomes = List.of(f1.get(15, TimeUnit.SECONDS), f2.get(15, TimeUnit.SECONDS));
            assertThat(outcomes).containsExactlyInAnyOrder("CONFIRMED", "STOCK_UNAVAILABLE");
            assertThat(availableQty(fixture.variantA32Id())).isEqualTo(0L);
            assertThat(confirmedQty(fixture.variantA32Id())).isEqualTo(1L);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void ca05MultiSkuOrderAllOrNothingReportsLackingSkuWithoutHoldingAvailableSku() {
        OrderResponse order1 = createCodOrder(fixture.buyerA(), List.of(
            new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1)
        ));
        OrderResponse order2 = createCodOrder(fixture.buyerB(), List.of(
            new CreateOrderCommand.ItemSnapshot(fixture.variantA16Id(), "Mẫu A15", fixture.skuA16(), "i5 / 16 / 512", 12, 16_900_000L, 1),
            new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1)
        ));

        orderService.confirmCodOrder(order1.id(), fixture.admin());
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(0L);
        assertThat(availableQty(fixture.variantA16Id())).isEqualTo(2L);

        assertThatThrownBy(() -> orderService.confirmCodOrder(order2.id(), fixture.admin()))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException app = (AppException) ex;
                assertThat(app.errorCode()).isEqualTo(InventoryErrorCode.STOCK_UNAVAILABLE);
                assertThat(app.fieldErrors()).containsKey(fixture.skuA32());
            });

        // A16 không bị giữ theo, order2 vẫn PENDING
        assertThat(availableQty(fixture.variantA16Id())).isEqualTo(2L);
        assertThat(orderService.getAdminOrderDetail(order2.id()).status()).isEqualTo(OrderStatus.PENDING);
    }

    @Test
    void ca06CancelConfirmedCodReleasesHoldOnceAndRejectsRepeatCancel() {
        OrderResponse order = createCodOrder(fixture.buyerA(), List.of(
            new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1)
        ));
        orderService.confirmCodOrder(order.id(), fixture.admin());
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(0L);

        orderService.cancelOrder(order.id(), fixture.admin(), "Khách yêu cầu hủy trước bàn giao");
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(1L);

        assertThatThrownBy(() -> orderService.cancelOrder(order.id(), fixture.admin(), "Hủy lần 2"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.ORDER_ALREADY_CANCELLED));
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(1L);
    }

    @Test
    void ca07ConcurrentCancelAndShipOnSameConfirmedOrderAllowsStrictlyOneOutcome() throws Exception {
        OrderResponse order = createCodOrder(fixture.buyerA(), List.of(
            new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1)
        ));
        orderService.confirmCodOrder(order.id(), fixture.admin());

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> cancelFuture = pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    orderService.cancelOrder(order.id(), fixture.admin(), "Hủy đồng thời");
                    return "CANCELLED";
                } catch (AppException ex) {
                    return ex.errorCode().code();
                }
            });
            Future<String> shipFuture = pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    orderService.shipOrder(order.id(), fixture.admin(), "VN-RACE");
                    return "SHIPPED";
                } catch (AppException ex) {
                    return ex.errorCode().code();
                }
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            String cancelOutcome = cancelFuture.get(15, TimeUnit.SECONDS);
            String shipOutcome = shipFuture.get(15, TimeUnit.SECONDS);
            OrderResponse finalOrder = orderService.getAdminOrderDetail(order.id());

            if (finalOrder.status() == OrderStatus.CANCELLED) {
                assertThat(cancelOutcome).isEqualTo("CANCELLED");
                assertThat(shipOutcome).isEqualTo("INVALID_TRANSITION");
                assertThat(availableQty(fixture.variantA32Id())).isEqualTo(1L);
                assertThat(onHandQty(fixture.variantA32Id())).isEqualTo(1L);
            } else {
                assertThat(finalOrder.status()).isEqualTo(OrderStatus.SHIPPING);
                assertThat(shipOutcome).isEqualTo("SHIPPED");
                assertThat(cancelOutcome).isEqualTo("CANNOT_CANCEL");
                assertThat(availableQty(fixture.variantA32Id())).isEqualTo(0L);
                assertThat(onHandQty(fixture.variantA32Id())).isEqualTo(0L);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void ca08Ca12AndReviewsCoverShipDeliverWarrantySnapshotImmunityAndReviewRules() {
        OrderResponse order = createCodOrder(fixture.buyerA(), List.of(
            new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1)
        ));
        Long orderItemId = order.items().getFirst().id();

        orderService.confirmCodOrder(order.id(), fixture.admin());
        orderService.shipOrder(order.id(), fixture.admin(), "VN-DELIV");
        assertThat(onHandQty(fixture.variantA32Id())).isEqualTo(0L);
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(0L);
        assertThat(warrantyService.listWarrantiesForOrder(order.id(), fixture.buyerA())).isEmpty();

        // Trước khi giao không được đánh giá
        assertThatThrownBy(() -> reviewService.createReview(order.id(), fixture.buyerA(), new CreateReviewRequest(orderItemId, 5, "Chưa giao")))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(ReviewErrorCode.ORDER_NOT_DELIVERED));

        // Giao thành công ngày 15/03/2026 VN
        clock.set(LocalDateTime.of(2026, 3, 15, 14, 0, 0).atZone(VN_ZONE).toInstant());
        OrderResponse delivered = orderService.deliverOrder(order.id(), fixture.admin());
        assertThat(delivered.status()).isEqualTo(OrderStatus.DELIVERED);
        assertThat(delivered.paymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(delivered.money().received()).isEqualTo(17_900_000L);
        assertThat(delivered.money().collectOnDelivery()).isEqualTo(0L);
        assertThat(closureQuery.hasPendingOrders(fixture.buyerA().id())).isFalse();

        // Ca 12: Sửa giá và bảo hành trên danh mục không làm đổi đơn đã đặt hay hạn bảo hành
        jdbc.update("UPDATE product_variants SET list_price = 21000000, warranty_months = 6 WHERE id = ?", fixture.variantA32Id());
        List<WarrantyItemResponse> warranties = warrantyService.listWarrantiesForOrder(order.id(), fixture.buyerA());
        assertThat(warranties).hasSize(1);
        assertThat(warranties.getFirst().warrantyMonths()).isEqualTo(12);
        assertThat(warranties.getFirst().startsOn()).isEqualTo(LocalDate.of(2026, 3, 15));
        assertThat(warranties.getFirst().expiresOn()).isEqualTo(LocalDate.of(2027, 3, 15));
        assertThat(warranties.getFirst().active()).isTrue();

        // Đánh giá: người khác bị từ chối (403)
        assertThatThrownBy(() -> reviewService.createReview(order.id(), fixture.buyerB(), new CreateReviewRequest(orderItemId, 5, "Đánh giá hộ")))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(ReviewErrorCode.REVIEW_ACCESS_DENIED));

        // Chủ đơn đánh giá lần đầu thành công -> lần 2 bị từ chối (409 ALREADY_REVIEWED)
        ReviewResponse created = reviewService.createReview(order.id(), fixture.buyerA(), new CreateReviewRequest(orderItemId, 5, "Đúng cấu hình, máy mát"));
        assertThat(created.rating()).isEqualTo(5);
        assertThat(reviewService.listProductReviews(fixture.productId())).hasSize(1);

        assertThatThrownBy(() -> reviewService.createReview(order.id(), fixture.buyerA(), new CreateReviewRequest(orderItemId, 4, "Lần 2")))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(ReviewErrorCode.ALREADY_REVIEWED));
    }

    @Test
    void ca09Ca10DeliveryFailedAndReturnInspectionQuarantinesDamagedLaptop() {
        OrderResponse order = createCodOrder(fixture.buyerA(), List.of(
            new CreateOrderCommand.ItemSnapshot(fixture.variantA16Id(), "Mẫu A15", fixture.skuA16(), "i5 / 16 / 512", 12, 16_900_000L, 1),
            new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1)
        ));
        orderService.confirmCodOrder(order.id(), fixture.admin());
        orderService.shipOrder(order.id(), fixture.admin(), "VN-RET");
        orderService.markOrderReturning(order.id(), fixture.admin(), "Khách từ chối nhận hàng");

        // Hàng đang quay về: chưa cộng kho, chưa thu tiền, chưa bảo hành, vẫn chặn đóng tài khoản
        assertThat(availableQty(fixture.variantA16Id())).isEqualTo(1L);
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(0L);
        assertThat(warrantyService.listWarrantiesForOrder(order.id(), fixture.buyerA())).isEmpty();
        assertThat(closureQuery.hasPendingOrders(fixture.buyerA().id())).isTrue();

        // Chưa nhận đủ số lượng -> từ chối và giữ RETURNING
        assertThatThrownBy(() -> orderService.completeOrderReturn(order.id(), fixture.admin(), List.of(
            new CompleteReturnLineRequest(fixture.variantA16Id(), 1, 0, null),
            new CompleteReturnLineRequest(fixture.variantA32Id(), 0, 0, null)
        ))).isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(OrderErrorCode.RETURN_QTY_MISMATCH));
        assertThat(orderService.getAdminOrderDetail(order.id()).status()).isEqualTo(OrderStatus.RETURNING);

        // Nhận đủ: A16 đạt (nhập lại), A32 móp (cách ly, delta=0, damaged_qty=1)
        OrderResponse returned = orderService.completeOrderReturn(order.id(), fixture.admin(), List.of(
            new CompleteReturnLineRequest(fixture.variantA16Id(), 1, 0, null),
            new CompleteReturnLineRequest(fixture.variantA32Id(), 0, 1, "Móp khung máy bên vận chuyển")
        ));

        assertThat(returned.status()).isEqualTo(OrderStatus.RETURNED);
        assertThat(returned.paymentStatus()).isEqualTo(PaymentStatus.UNPAID);
        assertThat(availableQty(fixture.variantA16Id())).isEqualTo(2L);
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(0L);
        assertThat(closureQuery.hasPendingOrders(fixture.buyerA().id())).isFalse();
    }

    @Test
    void ca11ActiveQrHoldUsesDatabaseRelativeFutureTimeAndCancelFlagsPendingRefund() {
        // Lấy thời điểm tương lai hợp lệ trong khung 08:00-20:30 VN tương đối theo đồng hồ DB
        // để hold_until luôn lớn hơn statement_timestamp() bất kể ngày/giờ chạy test.
        Instant createdAt = nextVnBusinessMorning();
        clock.set(createdAt);

        OrderResponse qrOrder = orderCreationService.createOrder(new CreateOrderCommand(
            fixture.buyerA().id(),
            UUID.randomUUID(),
            "DH" + fixture.tag() + "QR",
            "Khách A",
            "0901234567",
            "TP.HCM",
            PaymentMethod.QR,
            null,
            null,
            0L,
            0L,
            "LT" + fixture.tag(),
            createdAt,
            createdAt.plus(Duration.ofMinutes(15)),
            createdAt.plus(Duration.ofMinutes(30)),
            List.of(new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1))
        ));

        assertThat(temporaryQty(fixture.variantA32Id())).isEqualTo(1L);
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(0L);

        // Ghi nhận giao dịch ngân hàng VERIFIED và gọi OrderPaymentFacade.confirmQrOrderPaid trong cùng giao dịch
        TransactionTemplate tt = new TransactionTemplate(txManager);
        Long bankTxId = tt.execute(status -> {
            paymentFacade.markReported(qrOrder.id(), createdAt.plus(Duration.ofMinutes(5)));
            Long txId = jdbc.queryForObject(
                """
                INSERT INTO bank_transactions(receiving_account, bank_reference, amount, transfer_note,
                    credited_at, recorded_by, order_id, status, verified_by, verified_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'VERIFIED', ?, ?)
                RETURNING id
                """,
                Long.class,
                "VCB-DEMO",
                "BANK" + fixture.tag(),
                17_900_000L,
                "LT" + fixture.tag(),
                OffsetDateTime.ofInstant(createdAt.plus(Duration.ofMinutes(10)), ZoneOffset.UTC),
                fixture.admin().id(),
                qrOrder.id(),
                fixture.admin().id(),
                OffsetDateTime.ofInstant(createdAt.plus(Duration.ofMinutes(12)), ZoneOffset.UTC)
            );
            paymentFacade.confirmQrOrderPaid(qrOrder.id(), createdAt.plus(Duration.ofMinutes(12)), fixture.admin().id(), "Đủ tiền QR");
            return txId;
        });

        assertThat(confirmedQty(fixture.variantA32Id())).isEqualTo(1L);
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(0L);

        // Ca 11: Hủy đơn QR đã thanh toán trước bàn giao -> nhả hàng và chuyển bank_transactions sang PENDING hoàn
        OrderResponse cancelled = orderService.cancelOrder(qrOrder.id(), fixture.admin(), "Khách hủy đơn QR trước giao");
        assertThat(cancelled.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(cancelled.paymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(1L);

        String refundStatus = jdbc.queryForObject("SELECT refund_status FROM bank_transactions WHERE id = ?", String.class, bankTxId);
        Long refundAmount = jdbc.queryForObject("SELECT refund_amount FROM bank_transactions WHERE id = ?", Long.class, bankTxId);
        assertThat(refundStatus).isEqualTo("PENDING");
        assertThat(refundAmount).isEqualTo(17_900_000L);
    }

    @Test
    void expiredPendingQrOrderIsNotHeldInSkuInventoryAndExpiresCleanly() {
        Instant dbNow = databaseNow();
        Instant expiredCreatedAt = previousVnBusinessMorning(dbNow);
        clock.set(expiredCreatedAt);

        OrderResponse expiredQrOrder = orderCreationService.createOrder(new CreateOrderCommand(
            fixture.buyerA().id(),
            UUID.randomUUID(),
            "DH" + fixture.tag() + "EX",
            "Khách A",
            "0901234567",
            "TP.HCM",
            PaymentMethod.QR,
            null,
            null,
            0L,
            0L,
            "EX" + fixture.tag(),
            expiredCreatedAt,
            expiredCreatedAt.plus(Duration.ofMinutes(15)),
            expiredCreatedAt.plus(Duration.ofMinutes(30)),
            List.of(new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1))
        ));

        // Quá hạn hold_until <= statement_timestamp() -> sku_inventory không còn giữ tạm, tồn khả dụng = 1
        assertThat(temporaryQty(fixture.variantA32Id())).isEqualTo(0L);
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(1L);
        assertThat(paymentFacade.findOverduePendingQrOrderIds(dbNow)).contains(expiredQrOrder.id());

        TransactionTemplate tt = new TransactionTemplate(txManager);
        tt.executeWithoutResult(status ->
            paymentFacade.expireQrOrder(expiredQrOrder.id(), dbNow, null, null)
        );

        OrderResponse closed = orderService.getAdminOrderDetail(expiredQrOrder.id());
        assertThat(closed.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(closed.paymentStatus()).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(availableQty(fixture.variantA32Id())).isEqualTo(1L);
    }

    @Test
    void duplicateTransferCodeAcrossTwoBuyersReturnsConflictWithoutExtraOrderOrHistory() throws Exception {
        Instant createdAt = nextVnBusinessMorning();
        clock.set(createdAt);

        String sharedTransferCode = "LT" + fixture.tag() + "DUP";
        OrderResponse firstOrder = orderCreationService.createOrder(new CreateOrderCommand(
            fixture.buyerA().id(),
            UUID.randomUUID(),
            "DH" + fixture.tag() + "TC1",
            "Khách A",
            "0901234567",
            "TP.HCM",
            PaymentMethod.QR,
            null,
            null,
            0L,
            0L,
            sharedTransferCode,
            createdAt,
            createdAt.plus(Duration.ofMinutes(15)),
            createdAt.plus(Duration.ofMinutes(30)),
            List.of(new CreateOrderCommand.ItemSnapshot(fixture.variantA16Id(), "Mẫu A15", fixture.skuA16(), "i5 / 16 / 512", 12, 16_900_000L, 1))
        ));

        // Người mua thứ hai dùng orderCode và requestKey khác nhưng trùng transferCode -> 409 TRANSFER_CODE_CONFLICT
        CreateOrderCommand collidingCommand = new CreateOrderCommand(
            fixture.buyerB().id(),
            UUID.randomUUID(),
            "DH" + fixture.tag() + "TC2",
            "Khách B",
            "0902222333",
            "Hà Nội",
            PaymentMethod.QR,
            null,
            null,
            0L,
            0L,
            sharedTransferCode,
            createdAt,
            createdAt.plus(Duration.ofMinutes(15)),
            createdAt.plus(Duration.ofMinutes(30)),
            List.of(new CreateOrderCommand.ItemSnapshot(fixture.variantA16Id(), "Mẫu A15", fixture.skuA16(), "i5 / 16 / 512", 12, 16_900_000L, 1))
        );

        assertThatThrownBy(() -> orderCreationService.createOrder(collidingCommand))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException app = (AppException) ex;
                assertThat(app.errorCode()).isEqualTo(PaymentErrorCode.TRANSFER_CODE_CONFLICT);
                assertThat(app.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
            });

        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM orders WHERE transfer_code = ?",
            Integer.class, sharedTransferCode
        )).isEqualTo(1);
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM orders WHERE user_id = ?",
            Integer.class, fixture.buyerB().id()
        )).isZero();
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM order_status_history WHERE order_id = ?",
            Integer.class, firstOrder.id()
        )).isEqualTo(1);

        // Chạy đồng thời hai người mua khác nhau cùng một transferCode mới -> đúng 1 thắng, 1 nhận TRANSFER_CODE_CONFLICT
        orderService.cancelOrder(firstOrder.id(), fixture.admin(), "Dọn đơn QR cũ trước ca đua transferCode");
        String racingTransferCode = "LT" + fixture.tag() + "RACE";
        CreateOrderCommand raceA = new CreateOrderCommand(
            fixture.buyerA().id(),
            UUID.randomUUID(),
            "DH" + fixture.tag() + "R1",
            "Khách A",
            "0901234567",
            "TP.HCM",
            PaymentMethod.QR,
            null,
            null,
            0L,
            0L,
            racingTransferCode,
            createdAt,
            createdAt.plus(Duration.ofMinutes(15)),
            createdAt.plus(Duration.ofMinutes(30)),
            List.of(new CreateOrderCommand.ItemSnapshot(fixture.variantA16Id(), "Mẫu A15", fixture.skuA16(), "i5 / 16 / 512", 12, 16_900_000L, 1))
        );
        CreateOrderCommand raceB = new CreateOrderCommand(
            fixture.buyerB().id(),
            UUID.randomUUID(),
            "DH" + fixture.tag() + "R2",
            "Khách B",
            "0902222333",
            "Hà Nội",
            PaymentMethod.QR,
            null,
            null,
            0L,
            0L,
            racingTransferCode,
            createdAt,
            createdAt.plus(Duration.ofMinutes(15)),
            createdAt.plus(Duration.ofMinutes(30)),
            List.of(new CreateOrderCommand.ItemSnapshot(fixture.variantA16Id(), "Mẫu A15", fixture.skuA16(), "i5 / 16 / 512", 12, 16_900_000L, 1))
        );

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> fa = pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    orderCreationService.createOrder(raceA);
                    return "CREATED";
                } catch (AppException ex) {
                    return ex.errorCode().code();
                }
            });
            Future<String> fb = pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    orderCreationService.createOrder(raceB);
                    return "CREATED";
                } catch (AppException ex) {
                    return ex.errorCode().code();
                }
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<String> outcomes = List.of(fa.get(15, TimeUnit.SECONDS), fb.get(15, TimeUnit.SECONDS));
            assertThat(outcomes).containsExactlyInAnyOrder("CREATED", "TRANSFER_CODE_CONFLICT");

            Long winnerOrderId = jdbc.queryForObject(
                "SELECT id FROM orders WHERE transfer_code = ?",
                Long.class, racingTransferCode
            );
            assertThat(winnerOrderId).isNotNull();
            assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM orders WHERE transfer_code = ?",
                Integer.class, racingTransferCode
            )).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM order_items WHERE order_id = ?",
                Integer.class, winnerOrderId
            )).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM order_status_history WHERE order_id = ?",
                Integer.class, winnerOrderId
            )).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentCheckoutWithSameRequestKeyReturnsSameOrderIdWithSingleItemsAndHistory() throws Exception {
        UUID sharedKey = UUID.randomUUID();
        Instant createdAt = nextVnBusinessMorning();
        clock.set(createdAt);

        CreateOrderCommand command = new CreateOrderCommand(
            fixture.buyerA().id(),
            sharedKey,
            null,
            "Khách A",
            "0901234567",
            "123 Lê Lợi, Q.1, TP.HCM",
            PaymentMethod.QR,
            null,
            null,
            0L,
            0L,
            "IDEM" + fixture.tag(),
            createdAt,
            createdAt.plus(Duration.ofMinutes(15)),
            createdAt.plus(Duration.ofMinutes(30)),
            List.of(
                new CreateOrderCommand.ItemSnapshot(fixture.variantA16Id(), "Mẫu A15", fixture.skuA16(), "i5 / 16 / 512", 12, 16_900_000L, 1),
                new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1)
            )
        );

        AtomicInteger stockCheckExecutions = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        TransactionTemplate tt = new TransactionTemplate(txManager);

        try {
            // Mô phỏng chính xác giao dịch checkout TV2: khóa user -> kiểm tra requestKey -> kiểm kho -> tạo đơn
            Future<OrderResponse> first = pool.submit(() -> runConcurrentCheckout(tt, command, stockCheckExecutions, ready, start));
            Future<OrderResponse> second = pool.submit(() -> runConcurrentCheckout(tt, command, stockCheckExecutions, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            OrderResponse r1 = first.get(15, TimeUnit.SECONDS);
            OrderResponse r2 = second.get(15, TimeUnit.SECONDS);

            assertThat(r1.id()).isEqualTo(r2.id());
            assertThat(r1.orderCode()).isEqualTo(r2.orderCode());
            assertThat(stockCheckExecutions.get()).isEqualTo(1);

            Integer orderCount = jdbc.queryForObject(
                "SELECT count(*) FROM orders WHERE user_id = ? AND request_key = ?",
                Integer.class, fixture.buyerA().id(), sharedKey
            );
            Integer itemCount = jdbc.queryForObject(
                "SELECT count(*) FROM order_items WHERE order_id = ?",
                Integer.class, r1.id()
            );
            Integer historyCount = jdbc.queryForObject(
                "SELECT count(*) FROM order_status_history WHERE order_id = ? AND status = 'PENDING'",
                Integer.class, r1.id()
            );
            assertThat(orderCount).isEqualTo(1);
            assertThat(itemCount).isEqualTo(2);
            assertThat(historyCount).isEqualTo(1);
            assertThat(availableQty(fixture.variantA32Id())).isEqualTo(0L);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentDirectCreateOrderWithSameRequestKeyReturnsSameOrderId() throws Exception {
        UUID sharedKey = UUID.randomUUID();
        CreateOrderCommand command = new CreateOrderCommand(
            fixture.buyerB().id(),
            sharedKey,
            null,
            "Khách B",
            "0902222333",
            "456 Hai Bà Trưng, Q.1",
            PaymentMethod.COD,
            null,
            null,
            0L,
            0L,
            null,
            clock.now(),
            null,
            null,
            List.of(new CreateOrderCommand.ItemSnapshot(fixture.variantA16Id(), "Mẫu A15", fixture.skuA16(), "i5 / 16 / 512", 12, 16_900_000L, 1))
        );

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<OrderResponse> f1 = pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return orderCreationService.createOrder(command);
            });
            Future<OrderResponse> f2 = pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return orderCreationService.createOrder(command);
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            OrderResponse r1 = f1.get(15, TimeUnit.SECONDS);
            OrderResponse r2 = f2.get(15, TimeUnit.SECONDS);
            assertThat(r1.id()).isEqualTo(r2.id());
            assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM orders WHERE user_id = ? AND request_key = ?",
                Integer.class, fixture.buyerB().id(), sharedKey
            )).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM order_items WHERE order_id = ?",
                Integer.class, r1.id()
            )).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM order_status_history WHERE order_id = ? AND status = 'PENDING'",
                Integer.class, r1.id()
            )).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void realJwtEndToEndEnforcesOwnershipAdminLifecyclePublicReviewsAndCsrfOnV1ToV5Schema() throws Exception {
        AuthAccount buyerA = registerJwtAccount("jwt-a-" + fixture.tag() + "@tv3.test", "Khách JWT A", false);
        AuthAccount buyerB = registerJwtAccount("jwt-b-" + fixture.tag() + "@tv3.test", "Khách JWT B", false);
        AuthAccount admin = registerJwtAccount("jwt-admin-" + fixture.tag() + "@tv3.test", "Admin JWT", true);

        try {
            OrderResponse orderA = createCodOrder(
                new OrderActor(buyerA.userId(), buyerA.email(), "Khách JWT A", "CUSTOMER"),
                List.of(new CreateOrderCommand.ItemSnapshot(fixture.variantA32Id(), "Mẫu A15", fixture.skuA32(), "i5 / 32 / 512", 12, 17_900_000L, 1))
            );
            OrderResponse orderToCancel = createCodOrder(
                new OrderActor(buyerA.userId(), buyerA.email(), "Khách JWT A", "CUSTOMER"),
                List.of(new CreateOrderCommand.ItemSnapshot(fixture.variantA16Id(), "Mẫu A15", fixture.skuA16(), "i5 / 16 / 512", 12, 16_900_000L, 1))
            );
            Long orderItemId = orderA.items().getFirst().id();

            // 1. Khách A xem đơn của mình thành công bằng JWT thật (không dùng .with(user(...)))
            mvc.perform(get("/api/v1/orders").header("Authorization", buyerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

            mvc.perform(get("/api/v1/orders/" + orderA.id()).header("Authorization", buyerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderCode").value(orderA.orderCode()))
                .andExpect(jsonPath("$.customerCancellable").value(true))
                .andExpect(jsonPath("$.money.collectOnDelivery").value(0));

            // 2. Khách B không xem được đơn và không hủy được đơn của Khách A
            mvc.perform(get("/api/v1/orders/" + orderA.id()).header("Authorization", buyerB.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORDER_ACCESS_DENIED"));

            mvc.perform(withCsrf(post("/api/v1/orders/" + orderA.id() + "/cancel"), buyerB)
                    .header("Authorization", buyerB.bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"reason\":\"Hủy hộ\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORDER_ACCESS_DENIED"));

            // 3. Khách A không gọi được API quản trị (kể cả khi gửi CSRF hợp lệ)
            mvc.perform(withCsrf(post("/api/v1/admin/orders/" + orderA.id() + "/confirm"), buyerA)
                    .header("Authorization", buyerA.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

            // 4. Admin xử lý trọn vòng đời đơn bằng JWT thật + CSRF, và bị chặn nếu thiếu CSRF
            mvc.perform(post("/api/v1/admin/orders/" + orderA.id() + "/confirm")
                    .header("Authorization", admin.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));

            mvc.perform(withCsrf(post("/api/v1/admin/orders/" + orderA.id() + "/confirm"), admin)
                    .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

            mvc.perform(withCsrf(post("/api/v1/admin/orders/" + orderA.id() + "/ship"), admin)
                    .header("Authorization", admin.bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"trackingCode\":\"VN-JWT-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHIPPING"));

            mvc.perform(withCsrf(post("/api/v1/admin/orders/" + orderA.id() + "/deliver"), admin)
                    .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.customerCancellable").value(false))
                .andExpect(jsonPath("$.money.collectOnDelivery").value(0));

            // Admin hủy đơn qua /api/v1/admin/orders/{id}/cancel kèm CSRF
            mvc.perform(withCsrf(post("/api/v1/admin/orders/" + orderToCancel.id() + "/cancel"), admin)
                    .header("Authorization", admin.bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"reason\":\"Admin hủy theo yêu cầu khách\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

            // 5. Quyền đánh giá: Khách B bị 403, Khách A thiếu CSRF bị 403 CSRF_INVALID, Khách A đủ JWT+CSRF tạo 201
            String reviewBody = "{\"orderItemId\":" + orderItemId + ",\"rating\":5,\"body\":\"Máy chạy êm, đúng cấu hình\"}";
            mvc.perform(withCsrf(post("/api/v1/orders/" + orderA.id() + "/reviews"), buyerB)
                    .header("Authorization", buyerB.bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(reviewBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REVIEW_ACCESS_DENIED"));

            mvc.perform(post("/api/v1/orders/" + orderA.id() + "/reviews")
                    .header("Authorization", buyerA.bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(reviewBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));

            String createdReviewJson = mvc.perform(withCsrf(post("/api/v1/orders/" + orderA.id() + "/reviews"), buyerA)
                    .header("Authorization", buyerA.bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(reviewBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rating").value(5))
                .andReturn().getResponse().getContentAsString();
            long reviewId = json.readTree(createdReviewJson).get("id").asLong();

            // 6. Hai API GET Review công khai cho khách chưa đăng nhập -> 200 OK và không lộ ID nội bộ
            mvc.perform(get("/api/v1/products/" + fixture.productId() + "/reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(reviewId))
                .andExpect(jsonPath("$[0].userName").value("Khách JWT A"))
                .andExpect(jsonPath("$[0].sku").value(fixture.skuA32()))
                .andExpect(jsonPath("$[0].rating").value(5))
                .andExpect(jsonPath("$[0].body").value("Máy chạy êm, đúng cấu hình"))
                .andExpect(jsonPath("$[0].createdAt").isString())
                .andExpect(jsonPath("$[0].userId").doesNotHaveJsonPath())
                .andExpect(jsonPath("$[0].orderId").doesNotHaveJsonPath())
                .andExpect(jsonPath("$[0].orderItemId").doesNotHaveJsonPath())
                .andExpect(jsonPath("$[0].productId").doesNotHaveJsonPath())
                .andExpect(jsonPath("$[0].visible").doesNotHaveJsonPath());

            mvc.perform(get("/api/v1/products/" + fixture.productId() + "/reviews/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewCount").value(1))
                .andExpect(jsonPath("$.averageRating").value(5.0));

            // 7. Admin ẩn đánh giá -> công khai không còn thấy đánh giá bị ẩn
            mvc.perform(withCsrf(patch("/api/v1/admin/reviews/" + reviewId + "/visibility"), admin)
                    .header("Authorization", admin.bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"visible\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visible").value(false));

            mvc.perform(get("/api/v1/products/" + fixture.productId() + "/reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

            mvc.perform(get("/api/v1/products/" + fixture.productId() + "/reviews/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewCount").value(0));
        } finally {
            cleanupUsers(List.of(buyerA.userId(), buyerB.userId(), admin.userId()));
        }
    }

    private OrderResponse runConcurrentCheckout(
        TransactionTemplate tt,
        CreateOrderCommand command,
        AtomicInteger stockCheckExecutions,
        CountDownLatch ready,
        CountDownLatch start
    ) throws Exception {
        ready.countDown();
        start.await(5, TimeUnit.SECONDS);
        return tt.execute(status -> {
            Optional<OrderResponse> existing = orderCreationService.lockBuyerAndFindExistingOrder(
                command.userId(), command.requestKey()
            );
            if (existing.isPresent()) {
                return existing.get();
            }
            stockCheckExecutions.incrementAndGet();
            inventoryPort.requireStock(Map.of(
                fixture.variantA16Id(), 1,
                fixture.variantA32Id(), 1
            ));
            return orderCreationService.createOrder(command);
        });
    }

    private AuthAccount registerJwtAccount(String email, String fullName, boolean promoteToAdmin) throws Exception {
        String rawPassword = "Pass!" + UUID.randomUUID();
        Cookie initialCsrf = mvc.perform(get("/api/v1/health")).andReturn().getResponse().getCookie(CSRF_COOKIE);
        String registerPayload = json.writeValueAsString(Map.of(
            "email", email,
            "password", rawPassword,
            "fullName", fullName,
            "phone", "0901234567"
        ));
        MockHttpServletResponse res = mvc.perform(post("/api/v1/auth/register")
                .secure(true)
                .cookie(initialCsrf)
                .header(CSRF_HEADER, initialCsrf.getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerPayload))
            .andExpect(status().isCreated())
            .andReturn().getResponse();

        long userId = json.readTree(res.getContentAsByteArray()).at("/user/id").asLong();
        if (promoteToAdmin) {
            jdbc.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", userId);
        }
        String accessToken = json.readTree(res.getContentAsByteArray()).get("accessToken").asText();
        Cookie csrf = res.getCookie(CSRF_COOKIE);
        return new AuthAccount(userId, email, accessToken, csrf);
    }

    private static MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder req, AuthAccount account) {
        return req.secure(true).cookie(account.csrf()).header(CSRF_HEADER, account.csrf().getValue());
    }

    private Instant databaseNow() {
        OffsetDateTime ts = jdbc.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class);
        assertThat(ts).isNotNull();
        return ts.toInstant().truncatedTo(ChronoUnit.MICROS);
    }

    private Instant nextVnBusinessMorning() {
        return databaseNow().atZone(VN_ZONE).toLocalDate().plusDays(1).atTime(10, 0).atZone(VN_ZONE).toInstant();
    }

    private static Instant previousVnBusinessMorning(Instant dbNow) {
        return dbNow.atZone(VN_ZONE).toLocalDate().minusDays(1).atTime(10, 0).atZone(VN_ZONE).toInstant();
    }

    private String runConcurrentConfirm(Long orderId, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        start.await(5, TimeUnit.SECONDS);
        try {
            orderService.confirmCodOrder(orderId, fixture.admin());
            return "CONFIRMED";
        } catch (AppException ex) {
            return ex.errorCode().code();
        }
    }

    private OrderResponse createCodOrder(OrderActor buyer, List<CreateOrderCommand.ItemSnapshot> items) {
        return orderCreationService.createOrder(new CreateOrderCommand(
            buyer.id(),
            UUID.randomUUID(),
            null,
            buyer.fullName(),
            "0901234567",
            "123 Lê Lợi, Q.1, TP.HCM",
            PaymentMethod.COD,
            null,
            null,
            0L,
            0L,
            null,
            clock.now(),
            null,
            null,
            items
        ));
    }

    private long availableQty(long variantId) {
        Long val = jdbc.queryForObject("SELECT available_qty FROM sku_inventory WHERE variant_id = ?", Long.class, variantId);
        return val == null ? 0L : val;
    }

    private long temporaryQty(long variantId) {
        Long val = jdbc.queryForObject("SELECT temporary_qty FROM sku_inventory WHERE variant_id = ?", Long.class, variantId);
        return val == null ? 0L : val;
    }

    private long confirmedQty(long variantId) {
        Long val = jdbc.queryForObject("SELECT confirmed_qty FROM sku_inventory WHERE variant_id = ?", Long.class, variantId);
        return val == null ? 0L : val;
    }

    private long onHandQty(long variantId) {
        Long val = jdbc.queryForObject("SELECT on_hand FROM sku_inventory WHERE variant_id = ?", Long.class, variantId);
        return val == null ? 0L : val;
    }

    private Fixture createIsolatedFixture() {
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        Long adminId = jdbc.queryForObject(
            "INSERT INTO users(email, password_hash, full_name, role) VALUES (?, 'fixture', 'Admin TV3', 'ADMIN') RETURNING id",
            Long.class, "admin-" + tag + "@tv3.test"
        );
        Long buyerAId = jdbc.queryForObject(
            "INSERT INTO users(email, password_hash, full_name, role) VALUES (?, 'fixture', 'Khách A', 'CUSTOMER') RETURNING id",
            Long.class, "buyera-" + tag + "@tv3.test"
        );
        Long buyerBId = jdbc.queryForObject(
            "INSERT INTO users(email, password_hash, full_name, role) VALUES (?, 'fixture', 'Khách B', 'CUSTOMER') RETURNING id",
            Long.class, "buyerb-" + tag + "@tv3.test"
        );

        Long brandId = jdbc.queryForObject("INSERT INTO brands(name) VALUES (?) RETURNING id", Long.class, "Brand-" + tag);
        Long productId = jdbc.queryForObject(
            "INSERT INTO products(brand_id, name, slug) VALUES (?, ?, ?) RETURNING id",
            Long.class, brandId, "Mẫu A15 " + tag, "a15-" + tag.toLowerCase()
        );
        Long cpuId = jdbc.queryForObject(
            "INSERT INTO cpus(brand, series, model) VALUES ('Intel', 'Core i5', ?) RETURNING id",
            Long.class, "1335U-" + tag
        );
        Long gpuId = jdbc.queryForObject(
            "INSERT INTO gpus(brand, model, type) VALUES ('Intel', ?, 'INTEGRATED') RETURNING id",
            Long.class, "IrisXe-" + tag
        );
        String skuA16 = "A16_" + tag;
        String skuA32 = "A32_" + tag;
        Long variantA16Id = jdbc.queryForObject(
            """
            INSERT INTO product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months)
            VALUES (?, ?, ?, 16, 512, ?, 'Bạc', 16900000, 12) RETURNING id
            """,
            Long.class, productId, skuA16, cpuId, gpuId
        );
        Long variantA32Id = jdbc.queryForObject(
            """
            INSERT INTO product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months)
            VALUES (?, ?, ?, 32, 512, ?, 'Bạc', 17900000, 12) RETURNING id
            """,
            Long.class, productId, skuA32, cpuId, gpuId
        );
        Long supplierId = jdbc.queryForObject(
            "INSERT INTO suppliers(code, name) VALUES (?, ?) RETURNING id",
            Long.class, "SUP" + tag, "Supplier " + tag
        );
        jdbc.update(
            "INSERT INTO stock_movements(variant_id, kind, delta, supplier_id, reference_code, unit_cost, actor_id) VALUES (?, 'IMPORT', 2, ?, ?, 15000000, ?)",
            variantA16Id, supplierId, "PN" + tag, adminId
        );
        jdbc.update(
            "INSERT INTO stock_movements(variant_id, kind, delta, supplier_id, reference_code, unit_cost, actor_id) VALUES (?, 'IMPORT', 1, ?, ?, 16000000, ?)",
            variantA32Id, supplierId, "PN" + tag, adminId
        );

        return new Fixture(
            tag,
            new OrderActor(adminId, "admin-" + tag + "@tv3.test", "Admin TV3", "ADMIN"),
            new OrderActor(buyerAId, "buyera-" + tag + "@tv3.test", "Khách A", "CUSTOMER"),
            new OrderActor(buyerBId, "buyerb-" + tag + "@tv3.test", "Khách B", "CUSTOMER"),
            brandId,
            productId,
            cpuId,
            gpuId,
            variantA16Id,
            variantA32Id,
            skuA16,
            skuA32,
            supplierId
        );
    }

    private void cleanupFixture(Fixture f) {
        cleanupUsers(List.of(f.admin().id(), f.buyerA().id(), f.buyerB().id()), f);
    }

    private void cleanupUsers(List<Long> userIds) {
        cleanupUsers(userIds, null);
    }

    private void cleanupUsers(List<Long> userIds, Fixture f) {
        if (!userIds.isEmpty()) {
            String userPlaceholders = String.join(",", userIds.stream().map(id -> "?").toList());
            List<Long> orderIds = jdbc.queryForList(
                "SELECT id FROM orders WHERE user_id IN (" + userPlaceholders + ")",
                Long.class, userIds.toArray()
            );
            if (!orderIds.isEmpty()) {
                List<Object> params = new ArrayList<>(orderIds);
                String orderPlaceholders = String.join(",", orderIds.stream().map(id -> "?").toList());
                jdbc.update("DELETE FROM reviews WHERE order_item_id IN (SELECT id FROM order_items WHERE order_id IN (" + orderPlaceholders + "))", params.toArray());
                jdbc.update("DELETE FROM bank_transactions WHERE order_id IN (" + orderPlaceholders + ")", params.toArray());
                jdbc.update("DELETE FROM stock_movements WHERE order_id IN (" + orderPlaceholders + ")", params.toArray());
                jdbc.update("DELETE FROM order_status_history WHERE order_id IN (" + orderPlaceholders + ")", params.toArray());
                jdbc.update("DELETE FROM order_items WHERE order_id IN (" + orderPlaceholders + ")", params.toArray());
                jdbc.update("DELETE FROM orders WHERE id IN (" + orderPlaceholders + ")", params.toArray());
            }
            if (f != null) {
                jdbc.update("DELETE FROM stock_movements WHERE variant_id IN (?, ?)", f.variantA16Id(), f.variantA32Id());
                jdbc.update("DELETE FROM suppliers WHERE id = ?", f.supplierId());
                jdbc.update("DELETE FROM product_variants WHERE id IN (?, ?)", f.variantA16Id(), f.variantA32Id());
                jdbc.update("DELETE FROM products WHERE id = ?", f.productId());
                jdbc.update("DELETE FROM gpus WHERE id = ?", f.gpuId());
                jdbc.update("DELETE FROM cpus WHERE id = ?", f.cpuId());
                jdbc.update("DELETE FROM brands WHERE id = ?", f.brandId());
            }
            jdbc.update("DELETE FROM auth_refresh_history WHERE session_id IN (SELECT id FROM auth_sessions WHERE user_id IN (" + userPlaceholders + "))", userIds.toArray());
            jdbc.update("DELETE FROM auth_sessions WHERE user_id IN (" + userPlaceholders + ")", userIds.toArray());
            jdbc.update("DELETE FROM password_reset_requests WHERE user_id IN (" + userPlaceholders + ")", userIds.toArray());
            jdbc.update("DELETE FROM users WHERE id IN (" + userPlaceholders + ")", userIds.toArray());
        }
    }

    private record AuthAccount(long userId, String email, String accessToken, Cookie csrf) {
        String bearer() {
            return "Bearer " + accessToken;
        }
    }

    private record Fixture(
        String tag,
        OrderActor admin,
        OrderActor buyerA,
        OrderActor buyerB,
        Long brandId,
        Long productId,
        Long cpuId,
        Long gpuId,
        Long variantA16Id,
        Long variantA32Id,
        String skuA16,
        String skuA32,
        Long supplierId
    ) {
    }
}
