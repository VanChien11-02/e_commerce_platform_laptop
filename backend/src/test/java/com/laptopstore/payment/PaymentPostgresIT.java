package com.laptopstore.payment;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.IntegrationDatabase;
import com.laptopstore.auth.entity.AuthSession;
import com.laptopstore.auth.repository.AuthSessionRepository;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.config.OrderPaymentAdapter;
import com.laptopstore.payment.dto.BankTransactionResponse;
import com.laptopstore.payment.dto.ExpireOverdueResponse;
import com.laptopstore.payment.dto.RecordBankTransactionRequest;
import com.laptopstore.payment.dto.UpdateRefundRequest;
import com.laptopstore.payment.dto.VerifyQrOrderRequest;
import com.laptopstore.payment.dto.VerifyQrOrderResponse;
import com.laptopstore.payment.dto.VerifyQrOutcome;
import com.laptopstore.payment.entity.RefundStatus;
import com.laptopstore.payment.exception.PaymentDbExceptions;
import com.laptopstore.payment.exception.PaymentErrorCode;
import com.laptopstore.payment.port.OrderPaymentPort;
import com.laptopstore.payment.port.OrderRefundHook;
import com.laptopstore.payment.port.PaymentClock;
import com.laptopstore.payment.port.QrPaymentPolicy;
import com.laptopstore.payment.port.QrSessionTerms;
import com.laptopstore.payment.repository.JdbcOrderPaymentAdapter;
import com.laptopstore.payment.service.PaymentService;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.http.Cookie;
import java.security.KeyPair;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.UncategorizedDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("it")
@TestPropertySource(properties = "app.payment.scheduler.enabled=false")
@Import(PaymentPostgresIT.ControllableClockConfig.class)
class PaymentPostgresIT extends IntegrationDatabase {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String RECEIVING_ACCOUNT = "VCB-1029384756";
    private static final long SUBTOTAL = 17_600_000L;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private AuthSessionRepository authSessions;

    @Autowired
    private KeyPair keys;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private QrPaymentPolicy qrPaymentPolicy;

    @Autowired
    private OrderPaymentPort orderPaymentPort;

    @Autowired
    private OrderRefundHook orderRefundHook;

    @Autowired
    private MutablePaymentClock paymentClock;

    private final List<Long> createdOrderIds = new ArrayList<>();
    private final List<Long> createdTxIds = new ArrayList<>();
    private final List<Long> createdVariantIds = new ArrayList<>();
    private final List<Long> createdProductIds = new ArrayList<>();
    private final List<Long> createdCategoryIds = new ArrayList<>();
    private final List<Long> createdBrandIds = new ArrayList<>();
    private final List<Long> createdCpuIds = new ArrayList<>();
    private final List<Long> createdGpuIds = new ArrayList<>();
    private final List<Long> createdSupplierIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    private TransactionTemplate txTemplate;
    private Cookie csrfCookie;

    @BeforeEach
    void setUp() throws Exception {
        txTemplate = new TransactionTemplate(transactionManager);
        paymentClock.reset();
        csrfCookie = mvc.perform(get("/api/v1/health"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getCookie("XSRF-TOKEN");
        assertThat(csrfCookie).isNotNull();
    }

    @AfterEach
    void tearDown() {
        paymentClock.reset();
        deleteByIds("DELETE FROM bank_transactions WHERE id IN (%s)", createdTxIds);
        deleteByIds("DELETE FROM bank_transactions WHERE order_id IN (%s)", createdOrderIds);
        deleteByIds("DELETE FROM order_status_history WHERE order_id IN (%s)", createdOrderIds);
        deleteByIds("DELETE FROM stock_movements WHERE order_id IN (%s)", createdOrderIds);
        deleteByIds("DELETE FROM stock_movements WHERE variant_id IN (%s)", createdVariantIds);
        deleteByIds("DELETE FROM order_items WHERE order_id IN (%s)", createdOrderIds);
        deleteByIds("DELETE FROM orders WHERE id IN (%s)", createdOrderIds);
        deleteByIds("DELETE FROM product_variants WHERE id IN (%s)", createdVariantIds);
        deleteByIds("DELETE FROM product_categories WHERE product_id IN (%s)", createdProductIds);
        deleteByIds("DELETE FROM products WHERE id IN (%s)", createdProductIds);
        deleteByIds("DELETE FROM categories WHERE id IN (%s)", createdCategoryIds);
        deleteByIds("DELETE FROM brands WHERE id IN (%s)", createdBrandIds);
        deleteByIds("DELETE FROM cpus WHERE id IN (%s)", createdCpuIds);
        deleteByIds("DELETE FROM gpus WHERE id IN (%s)", createdGpuIds);
        deleteByIds("DELETE FROM suppliers WHERE id IN (%s)", createdSupplierIds);
        deleteByIds(
            "DELETE FROM auth_refresh_history WHERE session_id IN (SELECT id FROM auth_sessions WHERE user_id IN (%s))",
            createdUserIds
        );
        deleteByIds("DELETE FROM auth_sessions WHERE user_id IN (%s)", createdUserIds);
        deleteByIds("DELETE FROM users WHERE id IN (%s)", createdUserIds);

        createdTxIds.clear();
        createdOrderIds.clear();
        createdVariantIds.clear();
        createdProductIds.clear();
        createdCategoryIds.clear();
        createdBrandIds.clear();
        createdCpuIds.clear();
        createdGpuIds.clear();
        createdSupplierIds.clear();
        createdUserIds.clear();
    }

    @Test
    void wiresOrderPaymentAdapterInsteadOfJdbcFallback() {
        assertThat(orderPaymentPort)
            .isInstanceOf(OrderPaymentAdapter.class)
            .isNotInstanceOf(JdbcOrderPaymentAdapter.class);
        Object paymentServiceTarget = AopTestUtils.getUltimateTargetObject(paymentService);
        Object policyTarget = AopTestUtils.getUltimateTargetObject(qrPaymentPolicy);
        assertThat(ReflectionTestUtils.getField(paymentServiceTarget, "orderPaymentPort"))
            .isSameAs(orderPaymentPort);
        assertThat(ReflectionTestUtils.getField(policyTarget, "orderPaymentPort"))
            .isSameAs(orderPaymentPort);
    }

    @Test
    void realJwtAuthAndCsrf_enforcesOwnershipRoleAndAdminAuditTrail() throws Exception {
        Fixture f = createFixture(tomorrowAtVn(8, 0), SUBTOTAL);
        paymentClock.set(f.createdAt().plusSeconds(60));

        // 1. Khách B (JWT thật + CSRF hợp lệ) không xem và không báo chuyển được cho đơn của khách A.
        mvc.perform(asUser(get("/api/v1/orders/{orderId}/payment", f.orderId()), f.buyer2Token()))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.status").value(403))
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mvc.perform(withCsrf(asUser(post("/api/v1/orders/{orderId}/payment/report", f.orderId()), f.buyer2Token())))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.status").value(403))
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertThat(jdbcTemplate.queryForObject("SELECT reported_at FROM orders WHERE id = ?", Object.class, f.orderId()))
            .isNull();

        // 2. Khách A (JWT thật) xem được đơn của mình; thiếu CSRF khi báo chuyển nhận 403 CSRF_INVALID.
        mvc.perform(asUser(get("/api/v1/orders/{orderId}/payment", f.orderId()), f.buyer1Token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.orderId").value(f.orderId()));

        mvc.perform(asUser(post("/api/v1/orders/{orderId}/payment/report", f.orderId()), f.buyer1Token()))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("CSRF_INVALID"));

        // 3. CUSTOMER (JWT thật + CSRF hợp lệ) không được duyệt hay ghi giao dịch quản trị.
        mvc.perform(asUser(get("/api/v1/admin/payments/orders"), f.buyer1Token()))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mvc.perform(withCsrf(asUser(post("/api/v1/admin/payments/transactions"), f.buyer1Token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RecordBankTransactionRequest(
                    RECEIVING_ACCOUNT, "CUST01" + shortSuffix(), SUBTOTAL, f.createdAt().plusSeconds(30), f.transferCode(), null
                ))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // 4. ADMIN (JWT thật) thiếu CSRF nhận 403 CSRF_INVALID; có CSRF ghi đúng người tạo/đối soát.
        mvc.perform(asUser(post("/api/v1/admin/payments/transactions"), f.adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RecordBankTransactionRequest(
                    RECEIVING_ACCOUNT, "NOCSRF" + shortSuffix(), SUBTOTAL, f.createdAt().plusSeconds(30), f.transferCode(), null
                ))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("CSRF_INVALID"));

        long txId = recordTxViaMockMvc(f.adminToken(), RECEIVING_ACCOUNT, "JWT01" + shortSuffix(), SUBTOTAL, f.createdAt().plusSeconds(120), f.transferCode());
        mvc.perform(withCsrf(asUser(post("/api/v1/admin/payments/orders/{orderId}/verify", f.orderId()), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new VerifyQrOrderRequest(List.of(txId)))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outcome").value("CONFIRMED"));

        Map<String, Object> auditRow = jdbcTemplate.queryForMap(
            "SELECT recorded_by, verified_by FROM bank_transactions WHERE id = ?",
            txId
        );
        assertThat(((Number) auditRow.get("recorded_by")).longValue()).isEqualTo(f.adminId());
        assertThat(((Number) auditRow.get("verified_by")).longValue()).isEqualTo(f.adminId());
    }

    @Test
    void accountClosureRefundReader_blocksCancelledOrderWithPendingRefundAndAllowsAfterFullRefund() throws Exception {
        Fixture f = createFixture(tomorrowAtVn(8, 0), SUBTOTAL);
        Instant expiredAt = f.createdAt().plusSeconds(30 * 60);
        paymentClock.set(expiredAt);

        // Đóng đơn QR quá hạn -> CANCELLED, sau đó ghi nhận khoản tiền về muộn -> PENDING hoàn trên đơn CANCELLED.
        paymentService.expireOverdueQrOrders(f.adminId());
        long lateTxId = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "CLOS01" + shortSuffix(), SUBTOTAL, expiredAt.plusSeconds(60), f.transferCode());
        VerifyQrOrderResponse verifyResp = paymentService.verifyQrOrder(
            f.orderId(), f.adminId(), new VerifyQrOrderRequest(List.of(lateTxId))
        );
        assertThat(verifyResp.outcome()).isEqualTo(VerifyQrOutcome.CANCELLED_LATE_PAYMENT);

        // Đơn CANCELLED còn khoản PENDING -> ngừng tài khoản phải bị chặn 409 USER_HAS_PENDING_REFUND.
        mvc.perform(withCsrf(asUser(delete("/api/v1/admin/users/{id}", f.buyer1Id()), f.adminToken())))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("USER_HAS_PENDING_REFUND"));

        assertThat(jdbcTemplate.queryForObject("SELECT deleted_at FROM users WHERE id = ?", Object.class, f.buyer1Id()))
            .isNull();

        // Chốt hoàn đủ khoản PENDING -> ngừng tài khoản thành công 204 No Content.
        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", lateTxId), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(
                    RefundStatus.REFUNDED, SUBTOTAL, "RF-CLOS-" + shortSuffix(), "Hoan du truoc khi ngung tai khoan"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.refundStatus").value("REFUNDED"));

        mvc.perform(withCsrf(asUser(delete("/api/v1/admin/users/{id}", f.buyer1Id()), f.adminToken())))
            .andExpect(status().isNoContent());

        assertThat(jdbcTemplate.queryForObject("SELECT deleted_at FROM users WHERE id = ?", Object.class, f.buyer1Id()))
            .isNotNull();
    }

    @Test
    void ca05_verifyWithoutCustomerReport_confirmsOrderAndTransitionsSkuInventoryAndOrderMoney() throws Exception {
        Fixture f = createFixture(tomorrowAtVn(8, 0), SUBTOTAL);
        Instant creditedAt = f.createdAt().plusSeconds(4 * 60);
        paymentClock.set(f.createdAt().plusSeconds(6 * 60));

        String bankRef = "BANK01" + shortSuffix();
        long txId = recordTxViaMockMvc(f.adminToken(), RECEIVING_ACCOUNT, bankRef, SUBTOTAL, creditedAt, f.transferCode());

        mvc.perform(withCsrf(asUser(post("/api/v1/admin/payments/orders/{orderId}/verify", f.orderId()), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new VerifyQrOrderRequest(List.of(txId)))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outcome").value("CONFIRMED"))
            .andExpect(jsonPath("$.orderStatus").value("CONFIRMED"))
            .andExpect(jsonPath("$.paymentStatus").value("PAID"))
            .andExpect(jsonPath("$.money.received").value(SUBTOTAL))
            .andExpect(jsonPath("$.money.collectOnDelivery").value(0));

        Map<String, Object> orderRow = jdbcTemplate.queryForMap(
            "SELECT status, payment_status, paid_at, reported_at FROM orders WHERE id = ?",
            f.orderId()
        );
        assertThat(orderRow.get("status")).isEqualTo("CONFIRMED");
        assertThat(orderRow.get("payment_status")).isEqualTo("PAID");
        assertThat(orderRow.get("paid_at")).isNotNull();
        assertThat(orderRow.get("reported_at")).isNull();

        Integer confirmedHistoryCount = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM order_status_history WHERE order_id = ? AND status = 'CONFIRMED' AND actor_id = ?",
            Integer.class,
            f.orderId(),
            f.adminId()
        );
        assertThat(confirmedHistoryCount).isEqualTo(1);

        Map<String, Object> inv = readSkuInventory(f.variantId());
        assertThat(((Number) inv.get("on_hand")).longValue()).isEqualTo(1L);
        assertThat(((Number) inv.get("temporary_qty")).longValue()).isZero();
        assertThat(((Number) inv.get("confirmed_qty")).longValue()).isEqualTo(1L);
        assertThat(((Number) inv.get("available_qty")).longValue()).isZero();

        Map<String, Object> money = readOrderMoney(f.orderId());
        assertThat(((Number) money.get("received")).longValue()).isEqualTo(SUBTOTAL);
        assertThat(((Number) money.get("collect_on_delivery")).longValue()).isZero();

        // Kiểm tra cả tham số lọc null và không null qua JPQL trên PostgreSQL thật.
        mvc.perform(asUser(get("/api/v1/admin/payments/orders"), f.adminToken()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.orderId == " + f.orderId() + ")]").exists());

        mvc.perform(asUser(get("/api/v1/admin/payments/orders"), f.adminToken())
                .param("status", "CONFIRMED")
                .param("paymentStatus", "PAID"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.orderId == " + f.orderId() + ")]").exists());

        mvc.perform(asUser(get("/api/v1/admin/payments/transactions"), f.adminToken()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id == " + txId + ")]").exists());

        mvc.perform(asUser(get("/api/v1/admin/payments/transactions"), f.adminToken())
                .param("status", "VERIFIED"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id == " + txId + ")]").exists());

        mvc.perform(asUser(get("/api/v1/admin/payments/transactions"), f.adminToken())
                .param("status", "VERIFIED")
                .param("refundStatus", "NONE")
                .param("orderId", String.valueOf(f.orderId()))
                .param("keyword", f.transferCode().toLowerCase(Locale.ROOT)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(txId))
            .andExpect(jsonPath("$[0].bankReference").value(bankRef));
    }

    @Test
    void ca06_reportTransferIdempotentAfterPayBy_andExpireOverdueReleasesInventory() throws Exception {
        Fixture f = createFixture(tomorrowAtVn(8, 0), SUBTOTAL);
        Instant payBy = f.createdAt().plusSeconds(15 * 60);
        Instant holdUntil = f.createdAt().plusSeconds(30 * 60);

        paymentClock.set(f.createdAt().plusSeconds(60));
        mvc.perform(asUser(get("/api/v1/orders/{orderId}/payment", f.orderId()), f.buyer1Token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.qrVisible").value(true))
            .andExpect(jsonPath("$.canReport").value(true))
            .andExpect(jsonPath("$.canCancelUnpaid").value(true));

        mvc.perform(asUser(get("/api/v1/orders/{orderId}/payment", f.orderId()), f.buyer2Token()))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        Instant reportedAt = f.createdAt().plusSeconds(5 * 60);
        paymentClock.set(reportedAt);
        mvc.perform(withCsrf(asUser(post("/api/v1/orders/{orderId}/payment/report", f.orderId()), f.buyer1Token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.alreadyReported").value(false))
            .andExpect(jsonPath("$.paymentStatus").value("PENDING_VERIFICATION"))
            .andExpect(jsonPath("$.reportedAt").value(reportedAt.toString()))
            .andExpect(jsonPath("$.holdUntil").value(holdUntil.toString()));

        Map<String, Object> activeInv = readSkuInventory(f.variantId());
        assertThat(((Number) activeInv.get("temporary_qty")).longValue()).isEqualTo(1L);
        assertThat(((Number) activeInv.get("available_qty")).longValue()).isZero();

        // Đã quá payBy (15 phút) nhưng còn trước holdUntil (30 phút): retry báo chuyển khoản vẫn idempotent.
        paymentClock.set(f.createdAt().plusSeconds(20 * 60));
        mvc.perform(withCsrf(asUser(post("/api/v1/orders/{orderId}/payment/report", f.orderId()), f.buyer1Token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.alreadyReported").value(true))
            .andExpect(jsonPath("$.paymentStatus").value("PENDING_VERIFICATION"))
            .andExpect(jsonPath("$.reportedAt").value(reportedAt.toString()))
            .andExpect(jsonPath("$.payBy").value(payBy.toString()))
            .andExpect(jsonPath("$.holdUntil").value(holdUntil.toString()));

        // Chạm mốc holdUntil (30 phút): admin chạy dọn đơn quá hạn.
        paymentClock.set(holdUntil);
        mvc.perform(withCsrf(asUser(post("/api/v1/admin/payments/expire-overdue"), f.adminToken())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.expiredOrderIds[?(@ == " + f.orderId() + ")]").exists());

        Map<String, Object> orderRow = jdbcTemplate.queryForMap(
            "SELECT status, payment_status, cancel_reason FROM orders WHERE id = ?",
            f.orderId()
        );
        assertThat(orderRow.get("status")).isEqualTo("CANCELLED");
        assertThat(orderRow.get("payment_status")).isEqualTo("EXPIRED");
        assertThat((String) orderRow.get("cancel_reason")).isNotBlank();

        Long historyActorId = jdbcTemplate.queryForObject(
            "SELECT actor_id FROM order_status_history WHERE order_id = ? AND status = 'CANCELLED'",
            Long.class,
            f.orderId()
        );
        assertThat(historyActorId).isEqualTo(f.adminId());

        Map<String, Object> releasedInv = readSkuInventory(f.variantId());
        assertThat(((Number) releasedInv.get("temporary_qty")).longValue()).isZero();
        assertThat(((Number) releasedInv.get("available_qty")).longValue()).isEqualTo(1L);
    }

    @Test
    void yesterdayOverdueHold_releasesSkuInventoryBeforeExpiryJobRuns_andIsClosedByExpireJob() {
        Fixture f = createFixture(yesterdayAtVn(8, 0), SUBTOTAL);

        // View sku_inventory tự loại đơn QR hết hạn theo statement_timestamp() dù job chưa chạy.
        Map<String, Object> invBeforeJob = readSkuInventory(f.variantId());
        assertThat(((Number) invBeforeJob.get("on_hand")).longValue()).isEqualTo(1L);
        assertThat(((Number) invBeforeJob.get("temporary_qty")).longValue()).isZero();
        assertThat(((Number) invBeforeJob.get("available_qty")).longValue()).isEqualTo(1L);

        ExpireOverdueResponse response = paymentService.expireOverdueQrOrders(null);
        assertThat(response.expiredOrderIds()).contains(f.orderId());

        Map<String, Object> orderRow = jdbcTemplate.queryForMap(
            "SELECT status, payment_status FROM orders WHERE id = ?",
            f.orderId()
        );
        assertThat(orderRow.get("status")).isEqualTo("CANCELLED");
        assertThat(orderRow.get("payment_status")).isEqualTo("EXPIRED");

        Map<String, Object> history = jdbcTemplate.queryForMap(
            "SELECT status, actor_id FROM order_status_history WHERE order_id = ? AND status = 'CANCELLED'",
            f.orderId()
        );
        assertThat(history.get("actor_id")).isNull();
    }

    @Test
    void ca07_latePaymentAfterExpiryAndAfterCancel_linksPendingRefundWithoutReopeningOrder() throws Exception {
        Fixture f = createFixture(tomorrowAtVn(8, 0), SUBTOTAL);
        Instant expiredAt = f.createdAt().plusSeconds(30 * 60);
        paymentClock.set(expiredAt);

        ExpireOverdueResponse expireResult = paymentService.expireOverdueQrOrders(f.adminId());
        assertThat(expireResult.expiredOrderIds()).contains(f.orderId());

        long lateExpiredTxId = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "LATEEXP" + shortSuffix(), SUBTOTAL, expiredAt.plusSeconds(60), f.transferCode());
        mvc.perform(withCsrf(asUser(post("/api/v1/admin/payments/orders/{orderId}/verify", f.orderId()), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new VerifyQrOrderRequest(List.of(lateExpiredTxId)))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outcome").value("CANCELLED_LATE_PAYMENT"))
            .andExpect(jsonPath("$.orderStatus").value("CANCELLED"))
            .andExpect(jsonPath("$.paymentStatus").value("EXPIRED"));

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, f.orderId()))
            .isEqualTo("CANCELLED");
        assertThat(((Number) readSkuInventory(f.variantId()).get("available_qty")).longValue()).isEqualTo(1L);

        Map<String, Object> txRow = readBankTransaction(lateExpiredTxId);
        assertThat(txRow.get("status")).isEqualTo("VERIFIED");
        assertThat(txRow.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) txRow.get("refund_amount")).longValue()).isEqualTo(SUBTOTAL);
        assertThat(((Number) readOrderMoney(f.orderId()).get("refund_pending")).longValue()).isEqualTo(SUBTOTAL);

        // Đơn bị hủy thủ công (không qua EXPIRED): tiền chuyển muộn vẫn chỉ liên kết để chờ hoàn.
        long cancelledOrderId = insertQrOrder(
            f.buyer1Id(),
            f.variantId(),
            SUBTOTAL,
            tomorrowAtVn(9, 0),
            "DHCN" + shortSuffix(),
            "LTCN" + shortSuffix(),
            "CANCELLED",
            "UNPAID",
            null,
            null,
            "Khách chủ động hủy đơn"
        );
        long lateCancelTxId = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "LATECAN" + shortSuffix(), SUBTOTAL, tomorrowAtVn(9, 20), "LTCN");
        VerifyQrOrderResponse cancelVerify = paymentService.verifyQrOrder(
            cancelledOrderId,
            f.adminId(),
            new VerifyQrOrderRequest(List.of(lateCancelTxId))
        );
        assertThat(cancelVerify.outcome()).isEqualTo(VerifyQrOutcome.CANCELLED_LATE_PAYMENT);
        assertThat(cancelVerify.orderStatus()).isEqualTo("CANCELLED");
        assertThat(cancelVerify.paymentStatus()).isEqualTo("UNPAID");
        assertThat(((Number) readOrderMoney(cancelledOrderId).get("refund_pending")).longValue()).isEqualTo(SUBTOTAL);
    }

    @Test
    void ca08_concurrentVerifyAndExpireAtHoldUntil_producesSingleConsistentOutcomeWithoutDeadlock() throws Exception {
        Fixture f = createFixture(tomorrowAtVn(8, 0), SUBTOTAL);
        Instant holdUntil = f.createdAt().plusSeconds(30 * 60);
        long txId = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "RACE08" + shortSuffix(), SUBTOTAL, holdUntil, f.transferCode());
        paymentClock.set(holdUntil);

        Logger paymentServiceLogger = (Logger) LoggerFactory.getLogger(PaymentService.class);
        ListAppender<ILoggingEvent> logAppender = new ListAppender<>();
        logAppender.start();
        paymentServiceLogger.addAppender(logAppender);

        VerifyQrOrderResponse verifyResponse;
        ExpireOverdueResponse expireResponse;
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<VerifyQrOrderResponse> verifyFuture = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return paymentService.verifyQrOrder(f.orderId(), f.adminId(), new VerifyQrOrderRequest(List.of(txId)));
            });
            Future<ExpireOverdueResponse> expireFuture = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return paymentService.expireOverdueQrOrders(null);
            });

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            verifyResponse = verifyFuture.get(15, TimeUnit.SECONDS);
            expireResponse = expireFuture.get(15, TimeUnit.SECONDS);

            assertThat(verifyResponse.outcome())
                .isIn(VerifyQrOutcome.EXPIRED_LATE_PAYMENT, VerifyQrOutcome.CANCELLED_LATE_PAYMENT);
            assertThat(expireResponse).isNotNull();
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
            paymentServiceLogger.detachAppender(logAppender);
            logAppender.stop();
        }

        List<ILoggingEvent> warnOrErrorLogs = logAppender.list.stream()
            .filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
            .toList();
        assertThat(warnOrErrorLogs).isEmpty();

        Map<String, Object> orderRow = jdbcTemplate.queryForMap(
            "SELECT status, payment_status FROM orders WHERE id = ?",
            f.orderId()
        );
        assertThat(orderRow.get("status")).isEqualTo("CANCELLED");
        assertThat(orderRow.get("payment_status")).isEqualTo("EXPIRED");
        assertThat(((Number) readSkuInventory(f.variantId()).get("available_qty")).longValue()).isEqualTo(1L);

        Map<String, Object> txRow = readBankTransaction(txId);
        assertThat(txRow.get("order_id")).isEqualTo(f.orderId());
        assertThat(txRow.get("status")).isEqualTo("VERIFIED");
        assertThat(txRow.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) txRow.get("refund_amount")).longValue()).isEqualTo(SUBTOTAL);
        assertThat(((Number) readOrderMoney(f.orderId()).get("refund_pending")).longValue()).isEqualTo(SUBTOTAL);

        Integer cancelledHistoryCount = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM order_status_history WHERE order_id = ? AND status = 'CANCELLED'",
            Integer.class,
            f.orderId()
        );
        assertThat(cancelledHistoryCount).isEqualTo(1);

        Map<String, Object> cancelledHistory = jdbcTemplate.queryForMap(
            "SELECT actor_id FROM order_status_history WHERE order_id = ? AND status = 'CANCELLED'",
            f.orderId()
        );
        Long historyActorId = cancelledHistory.get("actor_id") == null
            ? null
            : ((Number) cancelledHistory.get("actor_id")).longValue();

        if (verifyResponse.outcome() == VerifyQrOutcome.EXPIRED_LATE_PAYMENT) {
            assertThat(historyActorId).isEqualTo(f.adminId());
            assertThat(expireResponse.expiredOrderIds()).doesNotContain(f.orderId());
        } else {
            assertThat(verifyResponse.outcome()).isEqualTo(VerifyQrOutcome.CANCELLED_LATE_PAYMENT);
            assertThat(historyActorId).isNull();
            assertThat(expireResponse.expiredOrderIds()).contains(f.orderId());
        }
    }

    @Test
    void ca09_concurrentVerifyTwoOrdersWithSameBankTx_allowsOnlyOneWinner_andBlocksDuplicateBankRef() throws Exception {
        Fixture f = createFixture(tomorrowAtVn(8, 0), SUBTOTAL);
        long order2VariantId = createVariantWithStock(f.adminId(), SUBTOTAL);
        long order2Id = insertQrOrder(
            f.buyer2Id(),
            order2VariantId,
            SUBTOTAL,
            tomorrowAtVn(8, 5),
            "DH09B" + shortSuffix(),
            "LT09B" + shortSuffix(),
            "PENDING",
            "UNPAID",
            null,
            null,
            null
        );
        paymentClock.set(f.createdAt().plusSeconds(10 * 60));

        String duplicateRef = "BANK09" + shortSuffix();
        long txId = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, duplicateRef, SUBTOTAL, f.createdAt().plusSeconds(2 * 60), f.transferCode());

        // Chặn trùng mã tham chiếu ngân hàng qua HTTP (trim + uppercase) -> 409 DUPLICATE_BANK_REF.
        mvc.perform(withCsrf(asUser(post("/api/v1/admin/payments/transactions"), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RecordBankTransactionRequest(
                    " " + RECEIVING_ACCOUNT + " ",
                    " " + duplicateRef.toLowerCase(Locale.ROOT) + " ",
                    SUBTOTAL,
                    f.createdAt().plusSeconds(3 * 60),
                    f.transferCode(),
                    "Bản sao trùng mã"
                ))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("DUPLICATE_BANK_REF"))
            .andExpect(jsonPath("$.fieldErrors").isMap());

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger conflictCount = new AtomicInteger();
        List<Throwable> unexpectedErrors = Collections.synchronizedList(new ArrayList<>());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Runnable task1 = () -> runVerifyRace(ready, start, f.orderId(), f.adminId(), txId, successCount, conflictCount, unexpectedErrors);
            Runnable task2 = () -> runVerifyRace(ready, start, order2Id, f.adminId(), txId, successCount, conflictCount, unexpectedErrors);
            Future<?> fut1 = executor.submit(task1);
            Future<?> fut2 = executor.submit(task2);

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            fut1.get(15, TimeUnit.SECONDS);
            fut2.get(15, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }

        assertThat(unexpectedErrors).isEmpty();
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(1);

        Map<String, Object> txRow = readBankTransaction(txId);
        assertThat(txRow.get("status")).isEqualTo("VERIFIED");
        long txOrderId = ((Number) txRow.get("order_id")).longValue();
        assertThat(txOrderId).isIn(f.orderId(), order2Id);

        List<Long> confirmedOrderIds = jdbcTemplate.queryForList(
            "SELECT id FROM orders WHERE id IN (?, ?) AND status = 'CONFIRMED' AND payment_status = 'PAID'",
            Long.class,
            f.orderId(),
            order2Id
        );
        assertThat(confirmedOrderIds).containsExactly(txOrderId);

        long winnerVariantId = txOrderId == f.orderId() ? f.variantId() : order2VariantId;
        long loserVariantId = txOrderId == f.orderId() ? order2VariantId : f.variantId();
        Map<String, Object> winnerInv = readSkuInventory(winnerVariantId);
        assertThat(((Number) winnerInv.get("confirmed_qty")).longValue()).isEqualTo(1L);
        assertThat(((Number) winnerInv.get("temporary_qty")).longValue()).isZero();
        assertThat(((Number) winnerInv.get("available_qty")).longValue()).isZero();
        Map<String, Object> loserInv = readSkuInventory(loserVariantId);
        assertThat(((Number) loserInv.get("confirmed_qty")).longValue()).isZero();
        assertThat(((Number) loserInv.get("temporary_qty")).longValue()).isEqualTo(1L);
        assertThat(((Number) loserInv.get("available_qty")).longValue()).isZero();
    }

    @Test
    void ca10_underpaidThenTopUp_underpaidThenExpire_overpaidMultiTxSplit_andDuplicateAfterPaid() throws Exception {
        Fixture f = createFixture(tomorrowAtVn(8, 0), SUBTOTAL);
        paymentClock.set(f.createdAt().plusSeconds(5 * 60));

        // 1. Chuyển thiếu kèm ID trùng [tx1, tx1]: chỉ tính 1 lần -> UNDERPAID_REVIEW_REQUIRED.
        long tx1 = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "U10A" + shortSuffix(), 10_000_000L, f.createdAt().plusSeconds(60), f.transferCode());
        VerifyQrOrderResponse underpaid = paymentService.verifyQrOrder(
            f.orderId(),
            f.adminId(),
            new VerifyQrOrderRequest(List.of(tx1, tx1))
        );
        assertThat(underpaid.outcome()).isEqualTo(VerifyQrOutcome.UNDERPAID_REVIEW_REQUIRED);
        assertThat(underpaid.netMatchedAmount()).isEqualTo(10_000_000L);
        assertThat(underpaid.missingAmount()).isEqualTo(7_600_000L);
        assertThat(underpaid.paymentStatus()).isEqualTo("REVIEW_REQUIRED");

        // Khi đơn ở REVIEW_REQUIRED, khách không được gọi report.
        mvc.perform(withCsrf(asUser(post("/api/v1/orders/{orderId}/payment/report", f.orderId()), f.buyer1Token())))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_QR_STATE"));

        // Bù phần còn thiếu -> CONFIRMED.
        long txTopUp = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "U10B" + shortSuffix(), 7_600_000L, f.createdAt().plusSeconds(120), f.transferCode());
        VerifyQrOrderResponse toppedUp = paymentService.verifyQrOrder(
            f.orderId(),
            f.adminId(),
            new VerifyQrOrderRequest(List.of(txTopUp))
        );
        assertThat(toppedUp.outcome()).isEqualTo(VerifyQrOutcome.CONFIRMED);
        assertThat(toppedUp.orderStatus()).isEqualTo("CONFIRMED");
        assertThat(toppedUp.paymentStatus()).isEqualTo("PAID");

        // Giao dịch chuyển trùng sau khi đơn đã CONFIRMED -> DUPLICATE_PAYMENT_PENDING_REFUND.
        long dupTx = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "DUP10" + shortSuffix(), 500_000L, f.createdAt().plusSeconds(180), f.transferCode());
        VerifyQrOrderResponse dupResp = paymentService.verifyQrOrder(
            f.orderId(),
            f.adminId(),
            new VerifyQrOrderRequest(List.of(dupTx))
        );
        assertThat(dupResp.outcome()).isEqualTo(VerifyQrOutcome.DUPLICATE_PAYMENT_PENDING_REFUND);
        Map<String, Object> dupRow = readBankTransaction(dupTx);
        assertThat(dupRow.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) dupRow.get("refund_amount")).longValue()).isEqualTo(500_000L);

        // 2. Chuyển thiếu rồi hết hạn 30 phút -> đơn EXPIRED và giao dịch VERIFIED tự nâng lên PENDING toàn phần.
        long orderExpireId = insertQrOrder(
            f.buyer2Id(),
            f.variantId(),
            SUBTOTAL,
            tomorrowAtVn(8, 0),
            "DH10E" + shortSuffix(),
            "LT10E" + shortSuffix(),
            "PENDING",
            "UNPAID",
            null,
            null,
            null
        );
        long partialTx = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "P10E" + shortSuffix(), 5_000_000L, tomorrowAtVn(8, 2), "LT10E");
        VerifyQrOrderResponse partialResp = paymentService.verifyQrOrder(
            orderExpireId,
            f.adminId(),
            new VerifyQrOrderRequest(List.of(partialTx))
        );
        assertThat(partialResp.outcome()).isEqualTo(VerifyQrOutcome.UNDERPAID_REVIEW_REQUIRED);

        paymentClock.set(tomorrowAtVn(8, 30));
        ExpireOverdueResponse expireResp = paymentService.expireOverdueQrOrders(f.adminId());
        assertThat(expireResp.expiredOrderIds()).contains(orderExpireId);

        Map<String, Object> partialRow = readBankTransaction(partialTx);
        assertThat(partialRow.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) partialRow.get("refund_amount")).longValue()).isEqualTo(5_000_000L);

        // 3. Chuyển thừa qua 2 giao dịch: phân bổ phần dư ngược từ tx2.
        long buyer3Id = insertUser("buyer3-" + shortSuffix().toLowerCase(Locale.ROOT) + "@example.test", "CUSTOMER");
        long overpayOrderId = insertQrOrder(
            buyer3Id,
            f.variantId(),
            SUBTOTAL,
            tomorrowAtVn(9, 0),
            "DH10O" + shortSuffix(),
            "LT10O" + shortSuffix(),
            "PENDING",
            "UNPAID",
            null,
            null,
            null
        );
        paymentClock.set(tomorrowAtVn(9, 10));
        long overTx1 = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "OV1" + shortSuffix(), 10_000_000L, tomorrowAtVn(9, 2), "LT10O");
        long overTx2 = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "OV2" + shortSuffix(), 8_000_000L, tomorrowAtVn(9, 3), "LT10O");
        VerifyQrOrderResponse overResp = paymentService.verifyQrOrder(
            overpayOrderId,
            f.adminId(),
            new VerifyQrOrderRequest(List.of(overTx1, overTx2))
        );
        assertThat(overResp.outcome()).isEqualTo(VerifyQrOutcome.CONFIRMED);
        assertThat(overResp.overpaidAmount()).isEqualTo(400_000L);

        Map<String, Object> overTx1Row = readBankTransaction(overTx1);
        Map<String, Object> overTx2Row = readBankTransaction(overTx2);
        assertThat(overTx1Row.get("refund_status")).isEqualTo("NONE");
        assertThat(((Number) overTx1Row.get("refund_amount")).longValue()).isZero();
        assertThat(overTx2Row.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) overTx2Row.get("refund_amount")).longValue()).isEqualTo(400_000L);

        Map<String, Object> overMoney = readOrderMoney(overpayOrderId);
        long received = ((Number) overMoney.get("received")).longValue();
        long refundPending = ((Number) overMoney.get("refund_pending")).longValue();
        assertThat(received - refundPending).isEqualTo(SUBTOTAL);
    }

    @Test
    void ca11_ca12_orderRefundHookAndUpdateRefundGuardsAndPostgresTransferLockedTrigger() throws Exception {
        Fixture f = createFixture(tomorrowAtVn(8, 0), SUBTOTAL);
        paymentClock.set(f.createdAt().plusSeconds(5 * 60));

        // 1. Chặn hoàn tiền khi đơn còn ở trạng thái PENDING.
        long pendingPartialTx = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "PEND11" + shortSuffix(), 5_000_000L, f.createdAt().plusSeconds(60), f.transferCode());
        paymentService.verifyQrOrder(f.orderId(), f.adminId(), new VerifyQrOrderRequest(List.of(pendingPartialTx)));
        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", pendingPartialTx), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.PENDING, 5_000_000L, null, "Thu hoan khi pending"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_PENDING_REFUND_FORBIDDEN"));

        // 2. Đơn đã CONFIRMED + chuyển thừa + có thêm 1 giao dịch đã REFUNDED.
        long paidOrderId = insertQrOrder(
            f.buyer2Id(),
            f.variantId(),
            SUBTOTAL,
            tomorrowAtVn(8, 10),
            "DH11P" + shortSuffix(),
            "LT11P" + shortSuffix(),
            "PENDING",
            "UNPAID",
            null,
            null,
            null
        );
        long txFull = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "F11" + shortSuffix(), 10_000_000L, tomorrowAtVn(8, 11), "LT11P");
        long txPartialExcess = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "E11" + shortSuffix(), 8_000_000L, tomorrowAtVn(8, 12), "LT11P");
        paymentClock.set(tomorrowAtVn(8, 15));
        paymentService.verifyQrOrder(paidOrderId, f.adminId(), new VerifyQrOrderRequest(List.of(txFull, txPartialExcess)));

        // Chặn hoàn vượt phần chuyển thừa (400.000 đ) khi đơn CONFIRMED.
        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", txPartialExcess), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.PENDING, 400_001L, null, "Vuot phan thua"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("REFUND_EXCEEDS_OVERPAYMENT"));

        // Chặn giảm PENDING hoặc chốt thiếu (100.000 đ < 400.000 đ) trên đơn CONFIRMED nhiều khoản thu và giữ nguyên PENDING 400.000 đ.
        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", txPartialExcess), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.PENDING, 100_000L, null, "Giam cho hoan"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("REFUND_AMOUNT_INSUFFICIENT"));

        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", txPartialExcess), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.REFUNDED, 100_000L, "RF-SHORT-M" + shortSuffix(), "Chot thieu"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("REFUND_AMOUNT_INSUFFICIENT"));

        Map<String, Object> stillPendingExcess = readBankTransaction(txPartialExcess);
        assertThat(stillPendingExcess.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) stillPendingExcess.get("refund_amount")).longValue()).isEqualTo(400_000L);

        // 2b. Đơn 17.600.000đ thu 1 khoản 18.000.000đ (PENDING 400.000đ): chốt 100.000đ bị từ chối và giữ PENDING 400.000đ, chốt đúng 400.000đ thành công.
        long singleOverpayOrderId = insertQrOrder(
            f.buyer2Id(),
            f.variantId(),
            SUBTOTAL,
            tomorrowAtVn(8, 12),
            "DH11S" + shortSuffix(),
            "LT11S" + shortSuffix(),
            "PENDING",
            "UNPAID",
            null,
            null,
            null
        );
        long singleOverpayTx = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "S11" + shortSuffix(), 18_000_000L, tomorrowAtVn(8, 13), "LT11S");
        paymentService.verifyQrOrder(singleOverpayOrderId, f.adminId(), new VerifyQrOrderRequest(List.of(singleOverpayTx)));

        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", singleOverpayTx), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.PENDING, 100_000L, null, "Giam cho hoan 1 khoan"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("REFUND_AMOUNT_INSUFFICIENT"));

        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", singleOverpayTx), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.REFUNDED, 100_000L, "RF-SHORT-S" + shortSuffix(), "Chot thieu 1 khoan"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("REFUND_AMOUNT_INSUFFICIENT"));

        Map<String, Object> singleStillPending = readBankTransaction(singleOverpayTx);
        assertThat(singleStillPending.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) singleStillPending.get("refund_amount")).longValue()).isEqualTo(400_000L);

        String exactExcessRef = "RF-400K-" + shortSuffix();
        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", singleOverpayTx), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.REFUNDED, 400_000L, exactExcessRef, "Hoan dung phan thua 400k"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.refundStatus").value("REFUNDED"))
            .andExpect(jsonPath("$.refundAmount").value(400_000L))
            .andExpect(jsonPath("$.refundReference").value(exactExcessRef));

        // Thêm 1 giao dịch trùng và hoàn trước bằng mã RF01.
        String dupRefundRef = "RF01" + shortSuffix();
        long txAlreadyRefunded = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "R11" + shortSuffix(), 500_000L, tomorrowAtVn(8, 13), "LT11P");
        paymentService.verifyQrOrder(paidOrderId, f.adminId(), new VerifyQrOrderRequest(List.of(txAlreadyRefunded)));
        BankTransactionResponse refundedResp = paymentService.updateRefund(
            txAlreadyRefunded,
            f.adminId(),
            new UpdateRefundRequest(RefundStatus.REFUNDED, 500_000L, dupRefundRef, "Hoan giao dich trung")
        );
        assertThat(refundedResp.refundStatus()).isEqualTo(RefundStatus.REFUNDED);
        assertThat(refundedResp.refundReference()).isEqualTo(dupRefundRef);

        // TV3 hủy đơn đã thanh toán -> gọi OrderRefundHook.
        jdbcTemplate.update(
            "UPDATE orders SET status = 'CANCELLED', cancel_reason = 'Khách yêu cầu hủy sau thanh toán' WHERE id = ?",
            paidOrderId
        );
        int upgradedCount = orderRefundHook.markOrderTransactionsPendingRefund(paidOrderId, "TV3 hủy đơn đã thanh toán");
        assertThat(upgradedCount).isEqualTo(2);

        Map<String, Object> txFullRow = readBankTransaction(txFull);
        Map<String, Object> txExcessRow = readBankTransaction(txPartialExcess);
        Map<String, Object> txRefundedRow = readBankTransaction(txAlreadyRefunded);
        assertThat(txFullRow.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) txFullRow.get("refund_amount")).longValue()).isEqualTo(10_000_000L);
        assertThat(txExcessRow.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) txExcessRow.get("refund_amount")).longValue()).isEqualTo(8_000_000L);
        assertThat(txRefundedRow.get("refund_status")).isEqualTo("REFUNDED");
        assertThat(((Number) txRefundedRow.get("refund_amount")).longValue()).isEqualTo(500_000L);
        assertThat(txRefundedRow.get("refund_reference")).isEqualTo(dupRefundRef);

        // Chặn giảm PENDING hoặc chốt thiếu trên đơn CANCELLED (nhiều khoản thu).
        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", txFull), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.PENDING, 5_000_000L, null, "Giam cho hoan don huy"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("REFUND_AMOUNT_INSUFFICIENT"));

        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", txFull), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.REFUNDED, 5_000_000L, "RF-C-SHORT" + shortSuffix(), "Chot thieu don huy"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("REFUND_AMOUNT_INSUFFICIENT"));

        Map<String, Object> txFullStillPending = readBankTransaction(txFull);
        assertThat(txFullStillPending.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) txFullStillPending.get("refund_amount")).longValue()).isEqualTo(10_000_000L);

        // Chặn trùng refund_reference sau chuẩn hóa.
        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", txFull), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(
                    RefundStatus.REFUNDED, 10_000_000L, " " + dupRefundRef.toLowerCase(Locale.ROOT) + " ", "Trung ma hoan"
                ))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("DUPLICATE_REFUND_REF"))
            .andExpect(jsonPath("$.fieldErrors").isMap());

        // 3. Cho phép NONE -> REFUNDED trực tiếp trên đơn CANCELLED (chỉ khi đủ toàn bộ số tiền giao dịch) và trên giao dịch UNMATCHED.
        long cancelledOrderId = insertQrOrder(
            f.buyer2Id(),
            f.variantId(),
            SUBTOTAL,
            tomorrowAtVn(9, 0),
            "DH11C" + shortSuffix(),
            "LT11C" + shortSuffix(),
            "CANCELLED",
            "UNPAID",
            null,
            null,
            "Đã hủy trước đó"
        );
        long cancelledNoneTx = insertVerifiedNoneTx(f.adminId(), cancelledOrderId, "C11N" + shortSuffix(), 300_000L, tomorrowAtVn(9, 5));
        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", cancelledNoneTx), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.REFUNDED, 100_000L, "RFC11S" + shortSuffix(), "Chot thieu don huy NONE"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("REFUND_AMOUNT_INSUFFICIENT"));

        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", cancelledNoneTx), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.REFUNDED, 300_000L, "RFC11" + shortSuffix(), "Hoan don da huy"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.refundStatus").value("REFUNDED"));

        long unmatchedDirectRefundTx = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "UNM11" + shortSuffix(), 250_000L, tomorrowAtVn(9, 6), "SAI NOI DUNG");
        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", unmatchedDirectRefundTx), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.REFUNDED, 250_000L, "RFU11" + shortSuffix(), "Hoan giao dich vo chu"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.refundStatus").value("REFUNDED"));

        // 4. Chặn khớp giao dịch UNMATCHED đang PENDING hoàn tiền.
        long unmatchedPendingTx = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "UNMP11" + shortSuffix(), 200_000L, tomorrowAtVn(9, 7), "CHU Y");
        paymentService.updateRefund(unmatchedPendingTx, f.adminId(), new UpdateRefundRequest(RefundStatus.PENDING, 200_000L, null, "Cho hoan"));
        mvc.perform(withCsrf(asUser(post("/api/v1/admin/payments/orders/{orderId}/verify", f.orderId()), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new VerifyQrOrderRequest(List.of(unmatchedPendingTx)))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("TX_REFUND_IN_PROGRESS"));

        // 5. Trigger PostgreSQL protect_transfer_update và ánh xạ PaymentDbExceptions -> 409 TRANSFER_LOCKED.
        mvc.perform(withCsrf(asUser(patch("/api/v1/admin/payments/transactions/{txId}/refund", txAlreadyRefunded), f.adminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdateRefundRequest(RefundStatus.REFUNDED, 500_000L, "RF02" + shortSuffix(), "Thu ghi de lan 2"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("TRANSFER_LOCKED"))
            .andExpect(jsonPath("$.message").value(PaymentErrorCode.TRANSFER_LOCKED.message()))
            .andExpect(jsonPath("$.fieldErrors").isMap());

        UncategorizedDataAccessException dbTriggerEx = null;
        try {
            jdbcTemplate.update(
                "UPDATE bank_transactions SET order_id = ? WHERE id = ?",
                cancelledOrderId,
                txAlreadyRefunded
            );
        } catch (UncategorizedDataAccessException ex) {
            dbTriggerEx = ex;
        }
        assertThat(dbTriggerEx).isNotNull();
        RuntimeException translated = PaymentDbExceptions.translate(dbTriggerEx);
        assertThat(translated).isInstanceOf(AppException.class);
        assertThat(((AppException) translated).errorCode()).isEqualTo(PaymentErrorCode.TRANSFER_LOCKED);

        assertThatThrownBy(() -> jdbcTemplate.update(
            "UPDATE bank_transactions SET refund_reference = 'RF03' WHERE id = ?",
            txAlreadyRefunded
        ))
            .isInstanceOf(UncategorizedDataAccessException.class)
            .hasMessageContaining("TRANSFER_LOCKED");
    }

    @Test
    void qrPaymentPolicy_twoPhaseFlow_closesOverdueOrderBeforeStockLockAndIssuesValidDbTerms() {
        Fixture f = createFixture(tomorrowAtVn(8, 0), SUBTOTAL);
        // Khách có giao dịch chuyển thiếu đã VERIFIED trên đơn QR sắp quá hạn.
        long partialTx = recordTxDirect(f.adminId(), RECEIVING_ACCOUNT, "POL12" + shortSuffix(), 4_000_000L, tomorrowAtVn(8, 5), f.transferCode());
        paymentClock.set(tomorrowAtVn(8, 10));
        paymentService.verifyQrOrder(f.orderId(), f.adminId(), new VerifyQrOrderRequest(List.of(partialTx)));

        // Advance tới 08:35 VN (đơn cũ đã hết hạn 08:30 VN, vẫn trong khung giờ 08:00 - <20:30 VN).
        Instant newCheckoutAt = tomorrowAtVn(8, 35);
        paymentClock.set(newCheckoutAt);

        String newOrderCode = "DH90" + shortSuffix();
        String expectedTransferCode = "LT" + newOrderCode.substring(2);
        Long newOrderId = txTemplate.execute(status -> {
            qrPaymentPolicy.prepareBeforeStockLock(f.buyer1Id());

            jdbcTemplate.queryForObject(
                "SELECT require_stock(ARRAY[?]::bigint[], ARRAY[1]::integer[])",
                Object.class,
                f.variantId()
            );

            QrSessionTerms terms = qrPaymentPolicy.issueTermsAfterStockLock(newOrderCode);
            assertThat(terms.createdAt()).isEqualTo(newCheckoutAt);
            assertThat(terms.payBy()).isEqualTo(newCheckoutAt.plusSeconds(15 * 60));
            assertThat(terms.holdUntil()).isEqualTo(newCheckoutAt.plusSeconds(30 * 60));
            assertThat(terms.transferCode()).isEqualTo(expectedTransferCode);

            return jdbcTemplate.queryForObject(
                """
                INSERT INTO orders(order_code, user_id, request_key, recipient, phone, shipping_address,
                                   payment_method, payment_status, subtotal, transfer_code,
                                   created_at, pay_by, hold_until)
                VALUES (?, ?, ?, 'Khách QR', '0900000001', 'TP.HCM', 'QR', 'UNPAID', ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                newOrderCode,
                f.buyer1Id(),
                UUID.randomUUID(),
                SUBTOTAL,
                terms.transferCode(),
                toOffsetDateTime(terms.createdAt()),
                toOffsetDateTime(terms.payBy()),
                toOffsetDateTime(terms.holdUntil())
            );
        });
        assertThat(newOrderId).isNotNull();
        createdOrderIds.add(newOrderId);

        Map<String, Object> oldOrder = jdbcTemplate.queryForMap(
            "SELECT status, payment_status FROM orders WHERE id = ?",
            f.orderId()
        );
        assertThat(oldOrder.get("status")).isEqualTo("CANCELLED");
        assertThat(oldOrder.get("payment_status")).isEqualTo("EXPIRED");

        Map<String, Object> partialTxRow = readBankTransaction(partialTx);
        assertThat(partialTxRow.get("refund_status")).isEqualTo("PENDING");
        assertThat(((Number) partialTxRow.get("refund_amount")).longValue()).isEqualTo(4_000_000L);

        // Đang có đơn QR PENDING mới còn hạn -> chặn tạo thêm đơn QR khác.
        assertThatThrownBy(() -> qrPaymentPolicy.prepareBeforeStockLock(f.buyer1Id()))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(appEx.errorCode().code()).isEqualTo("PENDING_QR_EXISTS");
            });

        // Biên ngoài giờ 20:30:00 VN -> chặn cấp phiên QR.
        paymentClock.set(tomorrowAtVn(20, 30));
        assertThatThrownBy(() -> qrPaymentPolicy.issueTermsAfterStockLock("DH9002"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.errorCode().status()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(appEx.errorCode().code()).isEqualTo("QR_OUTSIDE_HOURS");
            });
    }

    @Test
    void listQrOrdersQueue_sortsPendingByHoldUntilAscAndNonPendingByCreatedAtDesc() throws Exception {
        String s = shortSuffix();
        String adminEmail = "admin-q-" + s.toLowerCase(Locale.ROOT) + "@example.test";
        long adminId = insertUser(adminEmail, "ADMIN");
        String adminToken = issueBearerToken(adminId);
        long buyer1Id = insertUser("buyer1-q-" + s.toLowerCase(Locale.ROOT) + "@example.test", "CUSTOMER");
        long buyer2Id = insertUser("buyer2-q-" + s.toLowerCase(Locale.ROOT) + "@example.test", "CUSTOMER");
        long variantId = createVariantWithStock(adminId, SUBTOTAL);

        long pendingLater = insertQrOrder(
            buyer1Id, variantId, SUBTOTAL, tomorrowAtVn(8, 20),
            "DHQ1" + s, "LTQ1" + s, "PENDING", "UNPAID", null, null, null
        );
        long pendingEarlier = insertQrOrder(
            buyer2Id, variantId, SUBTOTAL, tomorrowAtVn(8, 10),
            "DHQ2" + s, "LTQ2" + s, "PENDING", "UNPAID", null, null, null
        );
        long confirmedOlder = insertQrOrder(
            buyer1Id, variantId, SUBTOTAL, tomorrowAtVn(9, 0),
            "DHQ3" + s, "LTQ3" + s, "CONFIRMED", "PAID", null, tomorrowAtVn(9, 5), null
        );
        long cancelledNewer = insertQrOrder(
            buyer2Id, variantId, SUBTOTAL, tomorrowAtVn(10, 0),
            "DHQ4" + s, "LTQ4" + s, "CANCELLED", "EXPIRED", null, null, "Hết hạn giữ"
        );

        MvcResult result = mvc.perform(asUser(get("/api/v1/admin/payments/orders"), adminToken))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        List<Long> targetIds = List.of(pendingLater, pendingEarlier, confirmedOlder, cancelledNewer);
        List<Long> actualOrder = new ArrayList<>();
        for (JsonNode node : root) {
            long orderId = node.get("orderId").asLong();
            if (targetIds.contains(orderId)) {
                actualOrder.add(orderId);
            }
        }

        assertThat(actualOrder).containsExactly(pendingEarlier, pendingLater, cancelledNewer, confirmedOlder);
    }

    private void runVerifyRace(
        CountDownLatch ready,
        CountDownLatch start,
        Long orderId,
        Long adminId,
        Long txId,
        AtomicInteger successCount,
        AtomicInteger conflictCount,
        List<Throwable> unexpectedErrors
    ) {
        try {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) {
                unexpectedErrors.add(new AssertionError("Race start latch timed out"));
                return;
            }
            paymentService.verifyQrOrder(orderId, adminId, new VerifyQrOrderRequest(List.of(txId)));
            successCount.incrementAndGet();
        } catch (AppException ex) {
            if (ex.errorCode() == PaymentErrorCode.TX_ALREADY_USED) {
                conflictCount.incrementAndGet();
            } else {
                unexpectedErrors.add(ex);
            }
        } catch (Throwable ex) {
            unexpectedErrors.add(ex);
        }
    }

    private MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request, String bearerToken) {
        return request.header("Authorization", bearerToken);
    }

    private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request) {
        return request.cookie(csrfCookie).header("X-XSRF-TOKEN", csrfCookie.getValue());
    }

    private String issueBearerToken(long userId) throws Exception {
        Instant now = Instant.now();
        UUID sid = txTemplate.execute(
            status -> authSessions.save(new AuthSession(userId, UUID.randomUUID().toString(), now)).getId()
        );
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
            .issuer("laptop-store")
            .audience("laptop-store-api")
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(900)))
            .subject(Long.toString(userId))
            .claim("sid", sid.toString())
            .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        jwt.sign(new RSASSASigner(keys.getPrivate()));
        return "Bearer " + jwt.serialize();
    }

    private long recordTxViaMockMvc(
        String adminToken,
        String receivingAccount,
        String bankReference,
        long amount,
        Instant creditedAt,
        String content
    ) throws Exception {
        MvcResult result = mvc.perform(withCsrf(asUser(post("/api/v1/admin/payments/transactions"), adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RecordBankTransactionRequest(
                    receivingAccount,
                    bankReference,
                    amount,
                    creditedAt,
                    content,
                    "Ghi nhận qua MockMvc"
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        long txId = json.get("id").asLong();
        createdTxIds.add(txId);
        return txId;
    }

    private long recordTxDirect(
        Long adminId,
        String receivingAccount,
        String bankReference,
        long amount,
        Instant creditedAt,
        String content
    ) {
        BankTransactionResponse resp = paymentService.recordBankTransaction(
            adminId,
            new RecordBankTransactionRequest(receivingAccount, bankReference, amount, creditedAt, content, "Fixture tx")
        );
        createdTxIds.add(resp.id());
        return resp.id();
    }

    private long insertVerifiedNoneTx(Long adminId, Long orderId, String bankReference, long amount, Instant creditedAt) {
        Long txId = jdbcTemplate.queryForObject(
            """
            INSERT INTO bank_transactions(receiving_account, bank_reference, amount, transfer_note,
                                          credited_at, recorded_by, order_id, status, verified_by, verified_at,
                                          refund_status, refund_amount)
            VALUES (?, ?, ?, 'LEGACY', ?, ?, ?, 'VERIFIED', ?, ?, 'NONE', 0)
            RETURNING id
            """,
            Long.class,
            RECEIVING_ACCOUNT,
            bankReference,
            amount,
            toOffsetDateTime(creditedAt),
            adminId,
            orderId,
            adminId,
            toOffsetDateTime(creditedAt)
        );
        createdTxIds.add(txId);
        return txId;
    }

    private Fixture createFixture(Instant createdAt, long subtotal) {
        String s = shortSuffix();
        String adminEmail = "admin-" + s.toLowerCase(Locale.ROOT) + "@example.test";
        String buyer1Email = "buyer1-" + s.toLowerCase(Locale.ROOT) + "@example.test";
        String buyer2Email = "buyer2-" + s.toLowerCase(Locale.ROOT) + "@example.test";

        long adminId = insertUser(adminEmail, "ADMIN");
        long buyer1Id = insertUser(buyer1Email, "CUSTOMER");
        long buyer2Id = insertUser(buyer2Email, "CUSTOMER");

        String adminToken;
        String buyer1Token;
        String buyer2Token;
        try {
            adminToken = issueBearerToken(adminId);
            buyer1Token = issueBearerToken(buyer1Id);
            buyer2Token = issueBearerToken(buyer2Id);
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể tạo JWT cho fixture kiểm thử", ex);
        }

        long variantId = createVariantWithStock(adminId, subtotal);

        String orderCode = "DH" + s;
        String transferCode = "LT" + s;
        long orderId = insertQrOrder(
            buyer1Id,
            variantId,
            subtotal,
            createdAt,
            orderCode,
            transferCode,
            "PENDING",
            "UNPAID",
            null,
            null,
            null
        );

        return new Fixture(
            adminId, adminToken, buyer1Id, buyer1Token, buyer2Id, buyer2Token,
            variantId, orderId, orderCode, transferCode, createdAt
        );
    }

    private long createVariantWithStock(long adminId, long subtotal) {
        String s = shortSuffix();
        long brandId = jdbcTemplate.queryForObject("INSERT INTO brands(name) VALUES (?) RETURNING id", Long.class, "Brand-" + s);
        createdBrandIds.add(brandId);
        long categoryId = jdbcTemplate.queryForObject("INSERT INTO categories(name) VALUES (?) RETURNING id", Long.class, "Cat-" + s);
        createdCategoryIds.add(categoryId);
        long productId = jdbcTemplate.queryForObject(
            "INSERT INTO products(brand_id, name, slug) VALUES (?, ?, ?) RETURNING id",
            Long.class,
            brandId,
            "Laptop " + s,
            "laptop-" + s.toLowerCase(Locale.ROOT)
        );
        createdProductIds.add(productId);
        jdbcTemplate.update("INSERT INTO product_categories(product_id, category_id) VALUES (?, ?)", productId, categoryId);

        long cpuId = jdbcTemplate.queryForObject(
            "INSERT INTO cpus(brand, series, model) VALUES ('Intel', 'Core i5', ?) RETURNING id",
            Long.class,
            "1335U-" + s
        );
        createdCpuIds.add(cpuId);
        long gpuId = jdbcTemplate.queryForObject(
            "INSERT INTO gpus(brand, model, type) VALUES ('Intel', ?, 'INTEGRATED') RETURNING id",
            Long.class,
            "IrisXe-" + s
        );
        createdGpuIds.add(gpuId);

        long variantId = jdbcTemplate.queryForObject(
            """
            INSERT INTO product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months)
            VALUES (?, ?, ?, 32, 512, ?, 'Bac', ?, 12)
            RETURNING id
            """,
            Long.class,
            productId,
            "A32_" + s,
            cpuId,
            gpuId,
            subtotal
        );
        createdVariantIds.add(variantId);

        long supplierId = jdbcTemplate.queryForObject(
            "INSERT INTO suppliers(code, name) VALUES (?, ?) RETURNING id",
            Long.class,
            "SUP" + s,
            "NCC " + s
        );
        createdSupplierIds.add(supplierId);

        jdbcTemplate.update(
            """
            INSERT INTO stock_movements(variant_id, kind, delta, supplier_id, reference_code, unit_cost, actor_id)
            VALUES (?, 'IMPORT', 1, ?, ?, 16000000, ?)
            """,
            variantId,
            supplierId,
            "PN" + s,
            adminId
        );
        return variantId;
    }

    private long insertUser(String email, String role) {
        long userId = jdbcTemplate.queryForObject(
            "INSERT INTO users(email, password_hash, full_name, role) VALUES (?, 'fixture-only', ?, ?) RETURNING id",
            Long.class,
            email,
            role + " Fixture",
            role
        );
        createdUserIds.add(userId);
        return userId;
    }

    private long insertQrOrder(
        long userId,
        long variantId,
        long subtotal,
        Instant createdAt,
        String orderCode,
        String transferCode,
        String status,
        String paymentStatus,
        Instant reportedAt,
        Instant paidAt,
        String cancelReason
    ) {
        Instant payBy = createdAt.plusSeconds(15 * 60);
        Instant holdUntil = createdAt.plusSeconds(30 * 60);
        long orderId = jdbcTemplate.queryForObject(
            """
            INSERT INTO orders(order_code, user_id, request_key, recipient, phone, shipping_address,
                               status, payment_method, payment_status, subtotal, transfer_code,
                               created_at, pay_by, hold_until, reported_at, paid_at, cancel_reason)
            VALUES (?, ?, ?, 'Khách hàng', '0900000000', 'TP.HCM',
                    ?, 'QR', ?, ?, ?,
                    ?, ?, ?, ?, ?, ?)
            RETURNING id
            """,
            Long.class,
            orderCode,
            userId,
            UUID.randomUUID(),
            status,
            paymentStatus,
            subtotal,
            transferCode,
            toOffsetDateTime(createdAt),
            toOffsetDateTime(payBy),
            toOffsetDateTime(holdUntil),
            new SqlParameterValue(Types.TIMESTAMP_WITH_TIMEZONE, toOffsetDateTime(reportedAt)),
            new SqlParameterValue(Types.TIMESTAMP_WITH_TIMEZONE, toOffsetDateTime(paidAt)),
            cancelReason
        );
        createdOrderIds.add(orderId);

        jdbcTemplate.update(
            """
            INSERT INTO order_items(order_id, variant_id, product_name, sku, configuration,
                                    warranty_months, unit_price, quantity)
            VALUES (?, ?, 'Laptop Test', 'A32', 'i5 / 32 / 512', 12, ?, 1)
            """,
            orderId,
            variantId,
            subtotal
        );

        jdbcTemplate.update(
            "INSERT INTO order_status_history(order_id, status, actor_id, reason, changed_at) VALUES (?, 'PENDING', ?, 'Tạo đơn fixture', ?)",
            orderId,
            userId,
            toOffsetDateTime(createdAt)
        );
        return orderId;
    }

    private Map<String, Object> readSkuInventory(long variantId) {
        return jdbcTemplate.queryForMap(
            "SELECT on_hand, temporary_qty, confirmed_qty, available_qty FROM sku_inventory WHERE variant_id = ?",
            variantId
        );
    }

    private Map<String, Object> readOrderMoney(long orderId) {
        return jdbcTemplate.queryForMap(
            "SELECT total_due, received, refund_pending, refunded, collect_on_delivery FROM order_money WHERE order_id = ?",
            orderId
        );
    }

    private Map<String, Object> readBankTransaction(long txId) {
        return jdbcTemplate.queryForMap(
            "SELECT order_id, status, refund_status, refund_amount, refund_reference FROM bank_transactions WHERE id = ?",
            txId
        );
    }

    private void deleteByIds(String sqlTemplate, List<Long> ids) {
        if (ids.isEmpty()) {
            return;
        }
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        jdbcTemplate.update(sqlTemplate.formatted(placeholders), ids.toArray());
    }

    private static Instant tomorrowAtVn(int hour, int minute) {
        return LocalDate.now(VN_ZONE).plusDays(1).atTime(hour, minute).atZone(VN_ZONE).toInstant();
    }

    private static Instant yesterdayAtVn(int hour, int minute) {
        return LocalDate.now(VN_ZONE).minusDays(1).atTime(hour, minute).atZone(VN_ZONE).toInstant();
    }

    private static OffsetDateTime toOffsetDateTime(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static String shortSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private record Fixture(
        long adminId,
        String adminToken,
        long buyer1Id,
        String buyer1Token,
        long buyer2Id,
        String buyer2Token,
        long variantId,
        long orderId,
        String orderCode,
        String transferCode,
        Instant createdAt
    ) {
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ControllableClockConfig {
        @Bean
        @Primary
        MutablePaymentClock mutablePaymentClock(JdbcTemplate jdbcTemplate) {
            return new MutablePaymentClock(jdbcTemplate);
        }
    }

    static class MutablePaymentClock implements PaymentClock {
        private final JdbcTemplate jdbcTemplate;
        private final AtomicReference<Instant> fixedNow = new AtomicReference<>();

        MutablePaymentClock(JdbcTemplate jdbcTemplate) {
            this.jdbcTemplate = jdbcTemplate;
        }

        void set(Instant instant) {
            fixedNow.set(instant);
        }

        void reset() {
            fixedNow.set(null);
        }

        @Override
        public Instant now() {
            Instant override = fixedNow.get();
            if (override != null) {
                return override;
            }
            OffsetDateTime current = jdbcTemplate.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class);
            if (current == null) {
                throw new IllegalStateException("Không thể đọc clock_timestamp() từ PostgreSQL.");
            }
            return current.toInstant();
        }
    }
}
