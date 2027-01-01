package com.laptopstore.order;

import com.laptopstore.auth.SessionHttpTestSupport;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.config.AccountClosureChecksAdapter;
import com.laptopstore.config.OrderInventoryAdapter;
import com.laptopstore.config.OrderPaymentAdapter;
import com.laptopstore.inventory.exception.InventoryErrorCode;
import com.laptopstore.inventory.service.InventoryService;
import com.laptopstore.order.dto.CompleteReturnLineRequest;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.PaymentMethod;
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
import com.laptopstore.payment.dto.RecordBankTransactionRequest;
import com.laptopstore.payment.dto.UpdateRefundRequest;
import com.laptopstore.payment.dto.VerifyQrOrderRequest;
import com.laptopstore.payment.dto.VerifyQrOrderResponse;
import com.laptopstore.payment.dto.VerifyQrOutcome;
import com.laptopstore.payment.entity.RefundStatus;
import com.laptopstore.payment.port.OrderPaymentPort;
import com.laptopstore.payment.port.OrderRefundHook;
import com.laptopstore.payment.port.PaymentClock;
import com.laptopstore.payment.repository.JdbcOrderPaymentAdapter;
import com.laptopstore.payment.repository.PaymentRefundReader;
import com.laptopstore.payment.service.OrderRefundService;
import com.laptopstore.payment.service.PaymentService;
import com.laptopstore.payment.service.QrPaymentPolicyService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = "app.payment.scheduler.enabled=false")
@Import(OrderModuleIntegrationIT.SharedClockConfig.class)
class OrderModuleIntegrationIT extends SessionHttpTestSupport {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String RECEIVING_ACCOUNT = "VCB-1029384756";
    private static final Instant DEFAULT_VN_MORNING =
        LocalDateTime.of(2026, 12, 26, 10, 0, 0).atZone(VN_ZONE).toInstant();

    @TestConfiguration(proxyBeanMethods = false)
    static class SharedClockConfig {
        @Bean
        SharedControllableClock sharedControllableClock() {
            return new SharedControllableClock();
        }

        @Bean
        @Primary
        OrderClock sharedOrderClock(SharedControllableClock shared) {
            return shared::now;
        }

        @Bean
        @Primary
        PaymentClock sharedPaymentClock(SharedControllableClock shared) {
            return shared::now;
        }
    }

    static class SharedControllableClock {
        private final AtomicReference<Instant> current = new AtomicReference<>(DEFAULT_VN_MORNING);

        void set(Instant instant) {
            current.set(instant);
        }

        Instant now() {
            return current.get();
        }
    }

    @Autowired
    private SharedControllableClock sharedClock;

    @Autowired
    private OrderPaymentPort orderPaymentPort;

    @Autowired
    private OrderRefundPort orderRefundPort;

    @Autowired
    private OrderInventoryPort orderInventoryPort;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private QrPaymentPolicyService qrPaymentPolicyService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderCreationService orderCreationService;

    @Autowired
    private AccountClosureChecksAdapter closureChecksAdapter;

    @MockitoSpyBean
    private OrderPaymentFacade orderPaymentFacade;

    @MockitoSpyBean
    private OrderRefundHook orderRefundHook;

    @MockitoSpyBean
    private InventoryService inventoryService;

    @BeforeEach
    void resetSharedClockAndSpies() {
        sharedClock.set(DEFAULT_VN_MORNING);
        clearInvocations(orderPaymentFacade, orderRefundHook, inventoryService);
    }

    @Test
    void wiresRealCrossModuleAdaptersInsteadOfJdbcFallbacks() {
        // TV4 -> TV3: OrderPaymentAdapter (không dùng JdbcOrderPaymentAdapter)
        assertThat(orderPaymentPort)
            .isInstanceOf(OrderPaymentAdapter.class)
            .isNotInstanceOf(JdbcOrderPaymentAdapter.class);
        Object paymentServiceTarget = AopTestUtils.getUltimateTargetObject(paymentService);
        Object policyServiceTarget = AopTestUtils.getUltimateTargetObject(qrPaymentPolicyService);
        assertThat(ReflectionTestUtils.getField(paymentServiceTarget, "orderPaymentPort"))
            .isSameAs(orderPaymentPort);
        assertThat(ReflectionTestUtils.getField(policyServiceTarget, "orderPaymentPort"))
            .isSameAs(orderPaymentPort);

        // TV3 -> TV4: OrderRefundPort nối OrderRefundHook (OrderRefundService, không dùng JdbcOrderRefundAdapter)
        assertThat(orderRefundPort).isNotInstanceOf(JdbcOrderRefundAdapter.class);
        Object refundHookTarget = AopTestUtils.getUltimateTargetObject(orderRefundHook);
        assertThat(refundHookTarget).isInstanceOf(OrderRefundService.class);
        Object orderServiceTarget = AopTestUtils.getUltimateTargetObject(orderService);
        assertThat(ReflectionTestUtils.getField(orderServiceTarget, "refundPort"))
            .isSameAs(orderRefundPort);

        // TV3 -> TV5: OrderInventoryAdapter nối InventoryService (không dùng JdbcOrderInventoryAdapter)
        assertThat(orderInventoryPort)
            .isInstanceOf(OrderInventoryAdapter.class)
            .isNotInstanceOf(JdbcOrderInventoryAdapter.class);
        assertThat(ReflectionTestUtils.getField(orderServiceTarget, "inventoryPort"))
            .isSameAs(orderInventoryPort);

        // TV1 closure readers thật từ TV3 và TV4
        assertThat(closureChecksAdapter.orders()).get().isInstanceOf(OrderAccountClosureQuery.class);
        assertThat(closureChecksAdapter.refunds()).get().isInstanceOf(PaymentRefundReader.class);
    }

    @Test
    void paymentRestApiFlowsThroughOrderPaymentAdapterToFacadeWithSingleHistoryPerTransition() throws Exception {
        Fixture f = createFixture(2);
        Instant createdAt = DEFAULT_VN_MORNING;
        sharedClock.set(createdAt);

        OrderResponse qrOrder = createQrOrder(f.customerId(), f.variantId(), f.sku(), 1, 17_600_000L, "LTPAY" + f.tag(), createdAt);
        clearInvocations(orderPaymentFacade);

        // 1. Khách báo chuyển khoản qua REST API TV4 -> đi qua OrderPaymentAdapter -> OrderPaymentFacade.markReported đúng 1 lần
        Instant reportAt = createdAt.plus(Duration.ofMinutes(5));
        sharedClock.set(reportAt);
        mvc.perform(withJwtAndCsrf(post("/api/v1/orders/{orderId}/payment/report", qrOrder.id()), f.customerResp()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.paymentStatus").value("PENDING_VERIFICATION"))
            .andExpect(jsonPath("$.alreadyReported").value(false));

        verify(orderPaymentFacade, times(1)).markReported(qrOrder.id(), reportAt);

        // 2. Admin ghi nhận & duyệt đủ tiền qua REST API TV4 -> OrderPaymentFacade.confirmQrOrderPaid đúng 1 lần, đúng 1 dòng lịch sử CONFIRMED
        Instant verifyAt = createdAt.plus(Duration.ofMinutes(10));
        sharedClock.set(verifyAt);
        long txId = recordBankTx(f.adminId(), "BANKPAY" + f.tag(), 17_600_000L, createdAt.plusSeconds(120), qrOrder.transferCode());
        mvc.perform(withJwtAndCsrf(post("/api/v1/admin/payments/orders/{orderId}/verify", qrOrder.id()), f.adminResp())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new VerifyQrOrderRequest(List.of(txId)))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outcome").value("CONFIRMED"))
            .andExpect(jsonPath("$.orderStatus").value("CONFIRMED"))
            .andExpect(jsonPath("$.paymentStatus").value("PAID"));

        verify(orderPaymentFacade, times(1)).confirmQrOrderPaid(eq(qrOrder.id()), eq(verifyAt), eq(f.adminId()), any());
        assertThat(historyCount(qrOrder.id(), "CONFIRMED")).isEqualTo(1);

        // 3. Đơn QR khác quá hạn 30 phút -> gọi POST /api/v1/admin/payments/expire-overdue -> OrderPaymentFacade.expireQrOrder đúng 1 lần
        Instant overdueCreated = createdAt.plus(Duration.ofHours(1));
        sharedClock.set(overdueCreated);
        OrderResponse overdueOrder = createQrOrder(f.customerId(), f.variantId(), f.sku(), 1, 17_600_000L, "LTEXP" + f.tag(), overdueCreated);
        clearInvocations(orderPaymentFacade);

        Instant expireAt = overdueCreated.plus(Duration.ofMinutes(31));
        sharedClock.set(expireAt);
        mvc.perform(withJwtAndCsrf(post("/api/v1/admin/payments/expire-overdue"), f.adminResp()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.expiredOrderIds[?(@ == " + overdueOrder.id() + ")]").exists());

        verify(orderPaymentFacade, times(1)).expireQrOrder(eq(overdueOrder.id()), eq(expireAt), eq(f.adminId()), any());
        assertThat(historyCount(overdueOrder.id(), "CANCELLED")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, overdueOrder.id()))
            .isEqualTo("CANCELLED");
        assertThat(db.queryForObject("SELECT payment_status FROM orders WHERE id = ?", String.class, overdueOrder.id()))
            .isEqualTo("EXPIRED");
    }

    @Test
    void orderCancelAndReturnCallTv4HookAndTv5InventoryMergingOverpaymentAndPreservingRefunded() throws Exception {
        Fixture f = createFixture(3);
        Instant t0 = DEFAULT_VN_MORNING;
        sharedClock.set(t0);

        // --- A. Hủy đơn QR đã thanh toán thừa + có giao dịch đã REFUNDED ---
        OrderResponse cancelOrder = createQrOrder(f.customerId(), f.variantId(), f.sku(), 1, 17_600_000L, "LTCAN" + f.tag(), t0);

        long overpaidTx = recordBankTx(f.adminId(), "OVR1" + f.tag(), 18_000_000L, t0.plusSeconds(60), cancelOrder.transferCode());
        sharedClock.set(t0.plusSeconds(120));
        VerifyQrOrderResponse confirmed = paymentService.verifyQrOrder(
            cancelOrder.id(), f.adminId(), new VerifyQrOrderRequest(List.of(overpaidTx))
        );
        assertThat(confirmed.outcome()).isEqualTo(VerifyQrOutcome.CONFIRMED);
        assertThat(readTx(overpaidTx).get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) readTx(overpaidTx).get("refund_amount")).longValue()).isEqualTo(400_000L);

        // Giao dịch chuyển trùng sau PAID -> chốt REFUNDED trước khi hủy đơn
        long dupRefundedTx = recordBankTx(f.adminId(), "DUP1" + f.tag(), 500_000L, t0.plusSeconds(180), cancelOrder.transferCode());
        VerifyQrOrderResponse dupResp = paymentService.verifyQrOrder(
            cancelOrder.id(), f.adminId(), new VerifyQrOrderRequest(List.of(dupRefundedTx))
        );
        assertThat(dupResp.outcome()).isEqualTo(VerifyQrOutcome.DUPLICATE_PAYMENT_PENDING_REFUND);
        String keepRef = "RF-KEEP-" + f.tag();
        paymentService.updateRefund(
            dupRefundedTx,
            f.adminId(),
            new UpdateRefundRequest(RefundStatus.REFUNDED, 500_000L, keepRef, "Hoàn trùng trước khi hủy")
        );

        clearInvocations(orderRefundHook, inventoryService);
        OrderResponse cancelled = orderService.cancelOrder(cancelOrder.id(), f.adminActor(), "Khách hủy đơn QR trước bàn giao");

        assertThat(cancelled.status()).isEqualTo(OrderStatus.CANCELLED);
        verify(orderRefundHook, times(1)).markOrderTransactionsPendingRefund(eq(cancelOrder.id()), any());
        verify(inventoryService, times(1)).lockVariants(List.of(f.variantId()));

        // Tiền thừa đang PENDING (400k) được gộp trọn thành 18_000_000; giao dịch đã REFUNDED giữ nguyên
        Map<String, Object> overpaidAfter = readTx(overpaidTx);
        assertThat(overpaidAfter.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) overpaidAfter.get("refund_amount")).longValue()).isEqualTo(18_000_000L);
        assertThat((String) overpaidAfter.get("note")).contains("Khách hủy đơn QR trước bàn giao");

        Map<String, Object> refundedAfter = readTx(dupRefundedTx);
        assertThat(refundedAfter.get("refund_status")).isEqualTo("REFUNDED");
        assertThat(((Number) refundedAfter.get("refund_amount")).longValue()).isEqualTo(500_000L);
        assertThat(refundedAfter.get("refund_reference")).isEqualTo(keepRef);
        assertThat(availableQty(f.variantId())).isEqualTo(3L);

        // --- B. Bàn giao & nhận hoàn đơn QR (TV3 -> TV5 InventoryService + TV4 OrderRefundHook) ---
        Instant t1 = t0.plus(Duration.ofMinutes(20));
        sharedClock.set(t1);
        OrderResponse returnOrder = createQrOrder(f.customerId(), f.variantId(), f.sku(), 2, 16_900_000L, "LTRET" + f.tag(), t1);

        long overpaidRetTx = recordBankTx(f.adminId(), "OVR2" + f.tag(), 34_000_000L, t1.plusSeconds(60), returnOrder.transferCode());
        long dupRetRefundedTx = recordBankTx(f.adminId(), "DUP2" + f.tag(), 300_000L, t1.plusSeconds(120), returnOrder.transferCode());
        sharedClock.set(t1.plusSeconds(180));
        assertThat(paymentService.verifyQrOrder(returnOrder.id(), f.adminId(), new VerifyQrOrderRequest(List.of(overpaidRetTx))).outcome())
            .isEqualTo(VerifyQrOutcome.CONFIRMED);
        assertThat(paymentService.verifyQrOrder(returnOrder.id(), f.adminId(), new VerifyQrOrderRequest(List.of(dupRetRefundedTx))).outcome())
            .isEqualTo(VerifyQrOutcome.DUPLICATE_PAYMENT_PENDING_REFUND);
        String retKeepRef = "RF-RET-" + f.tag();
        paymentService.updateRefund(
            dupRetRefundedTx,
            f.adminId(),
            new UpdateRefundRequest(RefundStatus.REFUNDED, 300_000L, retKeepRef, "Hoàn khoản trùng trước giao")
        );

        clearInvocations(orderRefundHook, inventoryService);
        OrderResponse shipped = orderService.shipOrder(returnOrder.id(), f.adminActor(), "VN-INT-" + f.tag());
        assertThat(shipped.status()).isEqualTo(OrderStatus.SHIPPING);
        verify(inventoryService, times(1)).exportStock(returnOrder.id(), Map.of(f.variantId(), 2), f.adminId());
        assertThat(movementCount(returnOrder.id(), "EXPORT")).isEqualTo(1);
        assertThat(availableQty(f.variantId())).isEqualTo(1L);

        orderService.markOrderReturning(returnOrder.id(), f.adminActor(), "Khách từ chối nhận hàng");
        clearInvocations(orderRefundHook, inventoryService);

        OrderResponse returned = orderService.completeOrderReturn(returnOrder.id(), f.adminActor(), List.of(
            new CompleteReturnLineRequest(f.variantId(), 1, 1, "Một máy móp góc vỏ")
        ));

        assertThat(returned.status()).isEqualTo(OrderStatus.RETURNED);
        verify(inventoryService, times(1)).returnStock(eq(returnOrder.id()), anyList(), eq(f.adminId()));
        verify(orderRefundHook, times(1)).markOrderTransactionsPendingRefund(eq(returnOrder.id()), any());
        assertThat(movementCount(returnOrder.id(), "RETURN")).isEqualTo(1);
        assertThat(historyCount(returnOrder.id(), "RETURNED")).isEqualTo(1);
        // 1 máy đạt quay lại tồn bán (1 -> 2), 1 máy lỗi bị cách ly
        assertThat(availableQty(f.variantId())).isEqualTo(2L);

        Map<String, Object> retOverpaidAfter = readTx(overpaidRetTx);
        assertThat(retOverpaidAfter.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) retOverpaidAfter.get("refund_amount")).longValue()).isEqualTo(34_000_000L);
        Map<String, Object> retRefundedAfter = readTx(dupRetRefundedTx);
        assertThat(retRefundedAfter.get("refund_status")).isEqualTo("REFUNDED");
        assertThat(retRefundedAfter.get("refund_reference")).isEqualTo(retKeepRef);
    }

    @Test
    void refundHookFailureRollsBackOrderStatusHistoryAndInventoryMovements() throws Exception {
        Fixture f = createFixture(3);
        Instant t0 = DEFAULT_VN_MORNING;
        sharedClock.set(t0);

        // 1. Rollback khi hủy đơn QR CONFIRMED mà OrderRefundHook ném lỗi
        OrderResponse cancelOrder = createQrOrder(f.customerId(), f.variantId(), f.sku(), 1, 17_600_000L, "LTRB1" + f.tag(), t0);
        long tx1 = recordBankTx(f.adminId(), "RB1" + f.tag(), 17_600_000L, t0.plusSeconds(60), cancelOrder.transferCode());
        sharedClock.set(t0.plusSeconds(120));
        paymentService.verifyQrOrder(cancelOrder.id(), f.adminId(), new VerifyQrOrderRequest(List.of(tx1)));

        doThrow(new IllegalStateException("Simulated refund hook failure on cancel"))
            .when(orderRefundHook).markOrderTransactionsPendingRefund(eq(cancelOrder.id()), any());

        assertThatThrownBy(() -> orderService.cancelOrder(cancelOrder.id(), f.adminActor(), "Hủy gây rollback"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("Simulated refund hook failure on cancel");

        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, cancelOrder.id()))
            .isEqualTo("CONFIRMED");
        assertThat(db.queryForObject("SELECT cancel_reason FROM orders WHERE id = ?", String.class, cancelOrder.id()))
            .isNull();
        assertThat(historyCount(cancelOrder.id(), "CANCELLED")).isZero();
        assertThat(readTx(tx1).get("refund_status")).isEqualTo("NONE");

        // 2. Rollback khi hoàn tất nhận hoàn đơn QR RETURNING mà OrderRefundHook ném lỗi
        //    -> trạng thái đơn, lịch sử RETURNED và biến động kho RETURN của TV5 đều rollback cùng nhau
        Instant t1 = t0.plus(Duration.ofMinutes(15));
        sharedClock.set(t1);
        OrderResponse returnOrder = createQrOrder(f.customerId(), f.variantId(), f.sku(), 1, 17_600_000L, "LTRB2" + f.tag(), t1);
        long tx2 = recordBankTx(f.adminId(), "RB2" + f.tag(), 17_600_000L, t1.plusSeconds(60), returnOrder.transferCode());
        sharedClock.set(t1.plusSeconds(120));
        paymentService.verifyQrOrder(returnOrder.id(), f.adminId(), new VerifyQrOrderRequest(List.of(tx2)));
        orderService.shipOrder(returnOrder.id(), f.adminActor(), "VN-RB-" + f.tag());
        orderService.markOrderReturning(returnOrder.id(), f.adminActor(), "Giao thất bại kiểm tra rollback");
        long availableBeforeReturn = availableQty(f.variantId());

        doThrow(new IllegalStateException("Simulated refund hook failure on return"))
            .when(orderRefundHook).markOrderTransactionsPendingRefund(eq(returnOrder.id()), any());

        assertThatThrownBy(() -> orderService.completeOrderReturn(returnOrder.id(), f.adminActor(), List.of(
            new CompleteReturnLineRequest(f.variantId(), 1, 0, null)
        )))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("Simulated refund hook failure on return");

        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, returnOrder.id()))
            .isEqualTo("RETURNING");
        assertThat(historyCount(returnOrder.id(), "RETURNED")).isZero();
        assertThat(movementCount(returnOrder.id(), "RETURN")).isZero();
        assertThat(availableQty(f.variantId())).isEqualTo(availableBeforeReturn);
        assertThat(readTx(tx2).get("refund_status")).isEqualTo("NONE");
    }

    @Test
    void inventoryExportFailureRollsBackOrderShippingTransition() throws Exception {
        Fixture f = createFixture(1);
        Instant t0 = DEFAULT_VN_MORNING;
        sharedClock.set(t0);

        OrderResponse codOrder = orderCreationService.createOrder(new CreateOrderCommand(
            f.customerId(),
            UUID.randomUUID(),
            "DH-EXPFAIL-" + f.tag(),
            "Khách A",
            "0901234567",
            "TP.HCM",
            PaymentMethod.COD,
            null,
            null,
            0L,
            0L,
            null,
            t0,
            null,
            null,
            List.of(new CreateOrderCommand.ItemSnapshot(f.variantId(), "Laptop Int", f.sku(), "i5 / 16 / 512", 12, 16_900_000L, 1))
        ));
        orderService.confirmCodOrder(codOrder.id(), f.adminActor());

        // Xóa phiếu nhập để mô phỏng thiếu tồn vật lý khi bàn giao -> InventoryService.exportStock thật ném 409 INSUFFICIENT_ON_HAND
        db.update("DELETE FROM stock_movements WHERE variant_id = ?", f.variantId());
        clearInvocations(inventoryService);

        assertThatThrownBy(() -> orderService.shipOrder(codOrder.id(), f.adminActor(), "VN-FAIL"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(InventoryErrorCode.INSUFFICIENT_ON_HAND));

        verify(inventoryService, times(1)).exportStock(codOrder.id(), Map.of(f.variantId(), 1), f.adminId());
        assertThat(db.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, codOrder.id()))
            .isEqualTo("CONFIRMED");
        assertThat(historyCount(codOrder.id(), "SHIPPING")).isZero();
        assertThat(movementCount(codOrder.id(), "EXPORT")).isZero();
    }

    private Fixture createFixture(int initialStock) throws Exception {
        MockHttpServletResponse customerResp = signIn(true);
        long customerId = body(customerResp).at("/user/id").asLong();
        MockHttpServletResponse adminResp = registerOtherUser();
        long adminId = body(adminResp).at("/user/id").asLong();
        db.update("update users set role = 'ADMIN' where id = ?", adminId);
        OrderActor adminActor = new OrderActor(adminId, "admin@int.test", "Admin", "ADMIN");

        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        Long brandId = db.queryForObject("insert into brands(name) values (?) returning id", Long.class, "IntBrand-" + tag);
        Long productId = db.queryForObject("insert into products(brand_id, name, slug) values (?, ?, ?) returning id",
            Long.class, brandId, "IntLaptop " + tag, "int-" + tag.toLowerCase());
        Long cpuId = db.queryForObject("insert into cpus(brand, series, model) values ('Intel', 'Core i5', ?) returning id",
            Long.class, "IntCPU-" + tag);
        Long gpuId = db.queryForObject("insert into gpus(brand, model, type) values ('Intel', ?, 'INTEGRATED') returning id",
            Long.class, "IntGPU-" + tag);
        String sku = "INT_" + tag;
        Long variantId = db.queryForObject("""
                insert into product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months)
                values (?, ?, ?, 16, 512, ?, 'Bạc', 16900000, 12) returning id
                """, Long.class, productId, sku, cpuId, gpuId);
        Long supplierId = db.queryForObject("insert into suppliers(code, name) values (?, ?) returning id",
            Long.class, "INTSUP" + tag, "Int Supplier " + tag);
        db.update("""
                insert into stock_movements(variant_id, kind, delta, supplier_id, reference_code, unit_cost, actor_id)
                values (?, 'IMPORT', ?, ?, ?, 15000000, ?)
                """, variantId, initialStock, supplierId, "INTPN" + tag, adminId);

        return new Fixture(tag, customerResp, customerId, adminResp, adminId, adminActor, variantId, sku);
    }

    private OrderResponse createQrOrder(
        long customerId,
        long variantId,
        String sku,
        int qty,
        long unitPrice,
        String transferCode,
        Instant createdAt
    ) {
        return orderCreationService.createOrder(new CreateOrderCommand(
            customerId,
            UUID.randomUUID(),
            "DH-" + transferCode,
            "Khách A",
            "0901234567",
            "TP.HCM",
            PaymentMethod.QR,
            null,
            null,
            0L,
            0L,
            transferCode,
            createdAt,
            createdAt.plus(Duration.ofMinutes(15)),
            createdAt.plus(Duration.ofMinutes(30)),
            List.of(new CreateOrderCommand.ItemSnapshot(variantId, "IntLaptop", sku, "i5 / 16 / 512", 12, unitPrice, qty))
        ));
    }

    private long recordBankTx(long adminId, String bankRef, long amount, Instant creditedAt, String transferCode) {
        return paymentService.recordBankTransaction(
            adminId,
            new RecordBankTransactionRequest(RECEIVING_ACCOUNT, bankRef, amount, creditedAt, transferCode, null)
        ).id();
    }

    private MockHttpServletRequestBuilder withJwtAndCsrf(
        MockHttpServletRequestBuilder request,
        MockHttpServletResponse loginResp
    ) throws Exception {
        var csrf = loginResp.getCookie(CSRF);
        return request.secure(true)
            .cookie(csrf)
            .header(HEADER, csrf.getValue())
            .header("Authorization", "Bearer " + access(loginResp));
    }

    private int historyCount(long orderId, String status) {
        Integer count = db.queryForObject(
            "SELECT count(*) FROM order_status_history WHERE order_id = ? AND status = ?",
            Integer.class,
            orderId,
            status
        );
        return count == null ? 0 : count;
    }

    private int movementCount(long orderId, String kind) {
        Integer count = db.queryForObject(
            "SELECT count(*) FROM stock_movements WHERE order_id = ? AND kind = ?",
            Integer.class,
            orderId,
            kind
        );
        return count == null ? 0 : count;
    }

    private long availableQty(long variantId) {
        Long qty = db.queryForObject("SELECT available_qty FROM sku_inventory WHERE variant_id = ?", Long.class, variantId);
        return qty == null ? 0L : qty;
    }

    private Map<String, Object> readTx(long txId) {
        return db.queryForMap(
            "SELECT status, refund_status, refund_amount, refund_reference, note FROM bank_transactions WHERE id = ?",
            txId
        );
    }

    private record Fixture(
        String tag,
        MockHttpServletResponse customerResp,
        long customerId,
        MockHttpServletResponse adminResp,
        long adminId,
        OrderActor adminActor,
        long variantId,
        String sku
    ) {
    }
}
