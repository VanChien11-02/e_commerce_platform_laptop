package com.laptopstore.order;

import com.laptopstore.auth.SessionHttpTestSupport;
import com.laptopstore.inventory.dto.ImportBatchLineRequest;
import com.laptopstore.inventory.dto.ImportStockBatchRequest;
import com.laptopstore.order.dto.CancelOrderRequest;
import com.laptopstore.order.dto.CompleteReturnLineRequest;
import com.laptopstore.order.dto.CompleteReturnRequest;
import com.laptopstore.order.dto.MarkReturningRequest;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.dto.ShipOrderRequest;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.port.CreateOrderCommand;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.service.OrderCreationService;
import com.laptopstore.payment.dto.RecordBankTransactionRequest;
import com.laptopstore.payment.dto.UpdateRefundRequest;
import com.laptopstore.payment.dto.VerifyQrOrderRequest;
import com.laptopstore.payment.entity.RefundStatus;
import com.laptopstore.payment.port.PaymentClock;
import com.laptopstore.review.dto.CreateReviewRequest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử nghiệm thu end-to-end cho Issue #10 (TV3: đơn hàng, bảo hành và đánh giá bằng tài khoản thật).
 * Phối hợp xác thực JWT + CSRF thật (TV1), danh mục/tồn kho V6 thật (TV5), đối soát/hết hạn/hoàn tiền QR (TV4).
 */
@TestPropertySource(properties = "app.payment.scheduler.enabled=false")
@Import(Tv3Issue10AcceptanceIT.AcceptanceClockConfig.class)
class Tv3Issue10AcceptanceIT extends SessionHttpTestSupport {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String RECEIVING_ACCOUNT = "VCB-1029384756";
    // Đặt mốc cố định 10:00 giờ VN ngày kế tiếp để luôn nằm trong khung 08:00..20:30 VN
    // và bảo đảm hold_until > statement_timestamp() của view sku_inventory ở mọi thời điểm chạy CI.
    private static final Instant VN_DAYTIME =
        LocalDate.now(VN_ZONE).plusDays(1).atTime(10, 0).atZone(VN_ZONE).toInstant();

    @TestConfiguration(proxyBeanMethods = false)
    static class AcceptanceClockConfig {
        @Bean
        MutableClock acceptanceClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        OrderClock acceptanceOrderClock(MutableClock clock) {
            return clock::now;
        }

        @Bean
        @Primary
        PaymentClock acceptancePaymentClock(MutableClock clock) {
            return clock::now;
        }
    }

    static class MutableClock {
        private final AtomicReference<Instant> current = new AtomicReference<>(VN_DAYTIME);

        void set(Instant instant) {
            current.set(instant);
        }

        Instant now() {
            return current.get();
        }
    }

    @Autowired
    private MutableClock clock;

    @Autowired
    private OrderCreationService orderCreationService;

    @BeforeEach
    void resetClock() {
        clock.set(VN_DAYTIME);
    }

    @Test
    void verifiesFullIssue10AcceptanceMatrixAcrossTv1Tv3Tv4Tv5() throws Exception {
        // 1. Hai khách hàng thật (A, B) và một ADMIN thật với JWT + CSRF
        MockHttpServletResponse customerA = signIn(true);
        long customerAId = body(customerA).at("/user/id").asLong();
        MockHttpServletResponse customerB = registerOtherUser();
        long customerBId = body(customerB).at("/user/id").asLong();
        MockHttpServletResponse admin = registerOtherUser();
        long adminId = body(admin).at("/user/id").asLong();
        db.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", adminId);

        // 2. Lấy sản phẩm & SKU thật từ migration V6 (TV5) và nhập kho qua API thật của TV5
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        Long supplierId = db.queryForObject("SELECT id FROM suppliers WHERE code = 'NCC-DIGI'", Long.class);
        Long variantA15 = db.queryForObject("SELECT id FROM product_variants WHERE sku = 'A15-16'", Long.class);
        Long productA15 = db.queryForObject("SELECT product_id FROM product_variants WHERE id = ?", Long.class, variantA15);
        Long variantB14 = db.queryForObject("SELECT id FROM product_variants WHERE sku = 'B14-16'", Long.class);
        assertThat(supplierId).isNotNull();
        assertThat(variantA15).isNotNull();
        assertThat(productA15).isNotNull();
        assertThat(variantB14).isNotNull();

        long stockA15Before = availableQty(variantA15);
        long stockB14Before = availableQty(variantB14);

        mvc.perform(withAuth(post("/api/v1/admin/inventory/imports"), admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new ImportStockBatchRequest(
                    supplierId,
                    "PN-ISS10-" + tag,
                    List.of(
                        new ImportBatchLineRequest(variantA15, 6, 14_500_000L),
                        new ImportBatchLineRequest(variantB14, 4, 15_500_000L)
                    ),
                    "Nhập lô phục vụ nghiệm thu Issue #10"
                ))))
            .andExpect(status().isCreated());

        assertThat(availableQty(variantA15)).isEqualTo(stockA15Before + 6);
        assertThat(availableQty(variantB14)).isEqualTo(stockB14Before + 4);

        // 3. Tạo đơn COD của khách A (sẽ giao thành công) và đơn COD của khách B (kiểm tra cách ly dữ liệu)
        OrderResponse orderACodDeliver = createOrder(
            customerAId, "DH-A-DEL-" + tag, PaymentMethod.COD, null, VN_DAYTIME,
            variantA15, "Dell A15 Gen 13", "A15-16", "Intel Core i5-13420H / 16 GB / 512 GB", 12, 16_900_000L, 1
        );
        OrderResponse orderBCod = createOrder(
            customerBId, "DH-B-ISO-" + tag, PaymentMethod.COD, null, VN_DAYTIME.plusSeconds(30),
            variantB14, "Lenovo B14 Pro", "B14-16", "AMD Ryzen 7 7840U / 16 GB / 512 GB", 12, 17_500_000L, 1
        );
        long orderAItemId = orderACodDeliver.items().getFirst().id();

        // Khách A chỉ thấy đơn mình trên /orders và /orders/:id; khách B không đọc/hủy/xem bảo hành/đánh giá đơn A
        mvc.perform(withAuth(get("/api/v1/orders"), customerA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].orderCode", hasItem(orderACodDeliver.orderCode())))
            .andExpect(jsonPath("$[*].orderCode", not(hasItem(orderBCod.orderCode()))));

        mvc.perform(withAuth(get("/api/v1/orders/{id}", orderACodDeliver.id()), customerA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.orderCode").value(orderACodDeliver.orderCode()));

        mvc.perform(withAuth(get("/api/v1/orders/{id}", orderACodDeliver.id()), customerB))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ORDER_ACCESS_DENIED"));

        mvc.perform(withAuth(post("/api/v1/orders/{id}/cancel", orderACodDeliver.id()), customerB)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new CancelOrderRequest("Khách khác thử hủy"))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ORDER_ACCESS_DENIED"));

        mvc.perform(withAuth(get("/api/v1/orders/{id}/warranties", orderACodDeliver.id()), customerB))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ORDER_ACCESS_DENIED"));

        // Khách thường bị chặn ở /admin/orders
        mvc.perform(withAuth(get("/api/v1/admin/orders"), customerA))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Chưa giao: không có bảo hành và bị chặn đánh giá
        mvc.perform(withAuth(get("/api/v1/orders/{id}/warranties", orderACodDeliver.id()), customerA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));

        mvc.perform(withAuth(post("/api/v1/orders/{id}/reviews", orderACodDeliver.id()), customerA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new CreateReviewRequest(orderAItemId, 5, "Thử đánh giá sớm"))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("ORDER_NOT_DELIVERED"));

        // 4. Phối hợp TV1: khách A có đơn PENDING -> bị chặn ngưng tài khoản 409 USER_HAS_PENDING_ORDERS
        mvc.perform(withAuth(delete("/api/v1/admin/users/{id}", customerAId), admin))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("USER_HAS_PENDING_ORDERS"));

        // 5. Admin xử lý đơn COD: confirm -> ship -> deliver, tải lại kiểm tra lịch sử bền vững
        mvc.perform(withAuth(post("/api/v1/admin/orders/{id}/confirm", orderACodDeliver.id()), admin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(availableQty(variantA15)).isEqualTo(stockA15Before + 5);

        mvc.perform(withAuth(post("/api/v1/admin/orders/{id}/ship", orderACodDeliver.id()), admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new ShipOrderRequest("VN-ISS10-" + tag))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SHIPPING"))
            .andExpect(jsonPath("$.shippingTrackingCode").value("VN-ISS10-" + tag));

        mvc.perform(withAuth(post("/api/v1/admin/orders/{id}/deliver", orderACodDeliver.id()), admin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DELIVERED"))
            .andExpect(jsonPath("$.paymentStatus").value("PAID"));

        // Tải lại đơn từ cả admin và khách -> lịch sử đủ 4 bước PENDING -> CONFIRMED -> SHIPPING -> DELIVERED
        mvc.perform(withAuth(get("/api/v1/admin/orders/{id}", orderACodDeliver.id()), admin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.history", hasSize(4)))
            .andExpect(jsonPath("$.history[3].toStatus").value("DELIVERED"));

        // 6. Bảo hành & đánh giá sau giao: chỉ đúng khách & chặn đánh giá lặp & hiển thị đúng sản phẩm thật V6
        mvc.perform(withAuth(get("/api/v1/orders/{id}/warranties", orderACodDeliver.id()), customerA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].sku").value("A15-16"))
            .andExpect(jsonPath("$[0].warrantyMonths").value(12))
            .andExpect(jsonPath("$[0].active").value(true));

        // Khách B vẫn không được đánh giá đơn đã giao của khách A
        mvc.perform(withAuth(post("/api/v1/orders/{id}/reviews", orderACodDeliver.id()), customerB)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new CreateReviewRequest(orderAItemId, 1, "Khách khác thử đánh giá"))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("REVIEW_ACCESS_DENIED"));

        String reviewBody = "Nghiệm thu TV3 Issue #10: máy chạy êm " + tag;
        mvc.perform(withAuth(post("/api/v1/orders/{id}/reviews", orderACodDeliver.id()), customerA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new CreateReviewRequest(orderAItemId, 5, reviewBody))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.productId").value(productA15))
            .andExpect(jsonPath("$.sku").value("A15-16"));

        // Chặn đánh giá lặp cùng dòng đơn
        mvc.perform(withAuth(post("/api/v1/orders/{id}/reviews", orderACodDeliver.id()), customerA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new CreateReviewRequest(orderAItemId, 4, "Đánh giá lần hai"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ALREADY_REVIEWED"));

        // Đánh giá công khai hiển thị đúng productId thật của V6 và không lộ PII nội bộ
        mvc.perform(get("/api/v1/products/{productId}/reviews", productA15))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].body", hasItem(reviewBody)))
            .andExpect(jsonPath("$[0].userId").doesNotExist())
            .andExpect(jsonPath("$[0].orderId").doesNotExist());

        mvc.perform(get("/api/v1/products/{productId}/reviews/summary", productA15))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.productId").value(productA15))
            .andExpect(jsonPath("$.reviewCount").value(1))
            .andExpect(jsonPath("$.averageRating").value(5.0));

        // 7. Hủy đơn QR chưa báo chuyển (trước payBy) -> giải phóng tồn giữ tạm
        OrderResponse qrCancelEarly = createOrder(
            customerAId, "DH-A-QRC-" + tag, PaymentMethod.QR, "LTQRC" + tag, VN_DAYTIME,
            variantA15, "Dell A15 Gen 13", "A15-16", "Intel Core i5-13420H / 16 GB / 512 GB", 12, 16_900_000L, 1
        );
        assertThat(availableQty(variantA15)).isEqualTo(stockA15Before + 4);

        clock.set(VN_DAYTIME.plus(Duration.ofMinutes(5)));
        mvc.perform(withAuth(post("/api/v1/orders/{id}/cancel", qrCancelEarly.id()), customerA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new CancelOrderRequest("Khách đổi cấu hình"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(availableQty(variantA15)).isEqualTo(stockA15Before + 5);

        // 8. Phối hợp TV4: xác nhận thanh toán QR -> CONFIRMED + PAID, sau đó admin hủy -> nhả tồn + tạo khoản chờ hoàn
        Instant qrPaidCreated = VN_DAYTIME.plus(Duration.ofMinutes(6));
        clock.set(qrPaidCreated);
        OrderResponse qrPaidCancel = createOrder(
            customerAId, "DH-A-QRP-" + tag, PaymentMethod.QR, "LTQRP" + tag, qrPaidCreated,
            variantA15, "Dell A15 Gen 13", "A15-16", "Intel Core i5-13420H / 16 GB / 512 GB", 12, 16_900_000L, 1
        );
        assertThat(availableQty(variantA15)).isEqualTo(stockA15Before + 4);

        clock.set(qrPaidCreated.plus(Duration.ofMinutes(2)));
        mvc.perform(withAuth(post("/api/v1/orders/{id}/payment/report", qrPaidCancel.id()), customerA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.paymentStatus").value("PENDING_VERIFICATION"));

        // Sau khi đã báo chuyển khoản, khách không được tự hủy đơn QR
        mvc.perform(withAuth(post("/api/v1/orders/{id}/cancel", qrPaidCancel.id()), customerA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new CancelOrderRequest("Thử hủy sau báo chuyển"))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("QR_REPORTED"));

        MvcResult txRes = mvc.perform(withAuth(post("/api/v1/admin/payments/transactions"), admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new RecordBankTransactionRequest(
                    RECEIVING_ACCOUNT, "BANK-ISS10-" + tag, 16_900_000L, qrPaidCreated.plusSeconds(90), qrPaidCancel.transferCode(), null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        long txId = json.readTree(txRes.getResponse().getContentAsByteArray()).at("/id").asLong();

        mvc.perform(withAuth(post("/api/v1/admin/payments/orders/{id}/verify", qrPaidCancel.id()), admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new VerifyQrOrderRequest(List.of(txId)))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outcome").value("CONFIRMED"))
            .andExpect(jsonPath("$.orderStatus").value("CONFIRMED"))
            .andExpect(jsonPath("$.paymentStatus").value("PAID"));

        // Admin hủy đơn QR đã thanh toán -> nhả tồn + tạo khoản chờ hoàn tiền
        mvc.perform(withAuth(post("/api/v1/admin/orders/{id}/cancel", qrPaidCancel.id()), admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new CancelOrderRequest("Khách yêu cầu hủy trước giao"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.money.refundPending").value(16_900_000L))
            .andExpect(jsonPath("$.history[?(@.toStatus == 'CANCELLED')].note", hasItem(containsString("chờ hoàn tiền"))));
        assertThat(availableQty(variantA15)).isEqualTo(stockA15Before + 5);

        // Phối hợp TV1 + TV4: hết đơn xử lý nhưng còn khoản chờ hoàn -> chặn ngưng tài khoản với 409 USER_HAS_PENDING_REFUND
        mvc.perform(withAuth(delete("/api/v1/admin/users/{id}", customerAId), admin))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("USER_HAS_PENDING_REFUND"));

        // 9. Phối hợp TV4: hết hạn đơn QR quá 30 phút -> CANCELLED + EXPIRED + nhả tồn giữ tạm
        Instant qrExpireCreated = VN_DAYTIME.plus(Duration.ofMinutes(15));
        clock.set(qrExpireCreated);
        OrderResponse qrOverdue = createOrder(
            customerAId, "DH-A-QRE-" + tag, PaymentMethod.QR, "LTQRE" + tag, qrExpireCreated,
            variantA15, "Dell A15 Gen 13", "A15-16", "Intel Core i5-13420H / 16 GB / 512 GB", 12, 16_900_000L, 1
        );
        assertThat(availableQty(variantA15)).isEqualTo(stockA15Before + 4);

        clock.set(qrExpireCreated.plus(Duration.ofMinutes(31)));
        mvc.perform(withAuth(post("/api/v1/admin/payments/expire-overdue"), admin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.expiredOrderIds", hasItem(qrOverdue.id().intValue())));

        mvc.perform(withAuth(get("/api/v1/admin/orders/{id}", qrOverdue.id()), admin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.paymentStatus").value("EXPIRED"));
        assertThat(availableQty(variantA15)).isEqualTo(stockA15Before + 5);

        // 10. Ca giao thất bại và nhận hàng quay về (2 máy: 1 đạt nhập kho, 1 lỗi cách ly)
        OrderResponse failReturnCod = createOrder(
            customerAId, "DH-A-RET-" + tag, PaymentMethod.COD, null, clock.now(),
            variantA15, "Dell A15 Gen 13", "A15-16", "Intel Core i5-13420H / 16 GB / 512 GB", 12, 16_900_000L, 2
        );
        mvc.perform(withAuth(post("/api/v1/admin/orders/{id}/confirm", failReturnCod.id()), admin))
            .andExpect(status().isOk());
        assertThat(availableQty(variantA15)).isEqualTo(stockA15Before + 3);

        mvc.perform(withAuth(post("/api/v1/admin/orders/{id}/ship", failReturnCod.id()), admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new ShipOrderRequest("VN-RET-" + tag))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SHIPPING"));

        mvc.perform(withAuth(post("/api/v1/admin/orders/{id}/returning", failReturnCod.id()), admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new MarkReturningRequest("Khách không nghe máy 3 lần"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RETURNING"));

        // Đang RETURNING vẫn chặn ngưng tài khoản
        mvc.perform(withAuth(delete("/api/v1/admin/users/{id}", customerAId), admin))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("USER_HAS_PENDING_ORDERS"));

        mvc.perform(withAuth(post("/api/v1/admin/orders/{id}/returned", failReturnCod.id()), admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new CompleteReturnRequest(List.of(
                    new CompleteReturnLineRequest(variantA15, 1, 1, "1 máy móp góc thùng khi hoàn về")
                )))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RETURNED"));

        // Chỉ 1 máy đạt cộng lại tồn bán (từ +3 lên +4), 1 máy lỗi bị cách ly
        assertThat(availableQty(variantA15)).isEqualTo(stockA15Before + 4);

        // 11. Hoàn tiền xong qua TV4 -> khách A không còn đơn xử lý hay khoản chờ hoàn -> ngưng tài khoản 204
        mvc.perform(withAuth(patch("/api/v1/admin/payments/transactions/{txId}/refund", txId), admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new UpdateRefundRequest(
                    RefundStatus.REFUNDED, 16_900_000L, "RF-ISS10-" + tag, "Hoàn tiền đơn QR đã hủy"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.refundStatus").value("REFUNDED"));

        mvc.perform(withAuth(delete("/api/v1/admin/users/{id}", customerAId), admin))
            .andExpect(status().isNoContent());
    }

    private OrderResponse createOrder(
        long customerId,
        String orderCode,
        PaymentMethod method,
        String transferCode,
        Instant createdAt,
        long variantId,
        String productName,
        String sku,
        String configuration,
        int warrantyMonths,
        long unitPrice,
        int quantity
    ) {
        return orderCreationService.createOrder(new CreateOrderCommand(
            customerId,
            UUID.randomUUID(),
            orderCode,
            "Khách Nghiệm Thu",
            "0901234567",
            "TP.HCM",
            method,
            null,
            null,
            0L,
            0L,
            transferCode,
            createdAt,
            method == PaymentMethod.QR ? createdAt.plus(Duration.ofMinutes(15)) : null,
            method == PaymentMethod.QR ? createdAt.plus(Duration.ofMinutes(30)) : null,
            List.of(new CreateOrderCommand.ItemSnapshot(
                variantId, productName, sku, configuration, warrantyMonths, unitPrice, quantity
            ))
        ));
    }

    private MockHttpServletRequestBuilder withAuth(
        MockHttpServletRequestBuilder request,
        MockHttpServletResponse session
    ) throws Exception {
        var csrf = session.getCookie(CSRF);
        return request.secure(true)
            .cookie(csrf)
            .header(HEADER, csrf.getValue())
            .header("Authorization", "Bearer " + access(session));
    }

    private long availableQty(long variantId) {
        Long qty = db.queryForObject(
            "SELECT available_qty FROM sku_inventory WHERE variant_id = ?",
            Long.class,
            variantId
        );
        return qty == null ? 0L : qty;
    }
}
