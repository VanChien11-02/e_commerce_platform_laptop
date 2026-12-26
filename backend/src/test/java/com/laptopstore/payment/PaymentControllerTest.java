package com.laptopstore.payment;

import com.laptopstore.common.AppException;
import com.laptopstore.common.GlobalExceptionHandler;
import com.laptopstore.config.SecurityConfig;
import com.laptopstore.payment.controller.AdminPaymentController;
import com.laptopstore.payment.controller.CustomerPaymentController;
import com.laptopstore.payment.dto.BankInfoResponse;
import com.laptopstore.payment.dto.BankTransactionResponse;
import com.laptopstore.payment.dto.ExpireOverdueResponse;
import com.laptopstore.payment.dto.OrderMoneyResponse;
import com.laptopstore.payment.dto.OrderPaymentDetailResponse;
import com.laptopstore.payment.dto.QrOrderQueueItemResponse;
import com.laptopstore.payment.dto.RecordBankTransactionRequest;
import com.laptopstore.payment.dto.ReportTransferResponse;
import com.laptopstore.payment.dto.UpdateRefundRequest;
import com.laptopstore.payment.dto.VerifyQrOrderRequest;
import com.laptopstore.payment.dto.VerifyQrOrderResponse;
import com.laptopstore.payment.dto.VerifyQrOutcome;
import com.laptopstore.payment.entity.BankTransactionStatus;
import com.laptopstore.payment.entity.RefundStatus;
import com.laptopstore.payment.repository.PaymentActor;
import com.laptopstore.payment.repository.PaymentActorResolver;
import com.laptopstore.payment.service.PaymentService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {CustomerPaymentController.class, AdminPaymentController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class PaymentControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-26T03:00:00Z");
    private static final Instant PAY_BY = Instant.parse("2026-12-26T03:15:00Z");
    private static final Instant HOLD_UNTIL = Instant.parse("2026-12-26T03:30:00Z");

    private static final PaymentActor CUSTOMER_ACTOR =
        new PaymentActor(20L, "customer@laptopstore.vn", "CUSTOMER", true);
    private static final PaymentActor ADMIN_ACTOR =
        new PaymentActor(99L, "admin@laptopstore.vn", "ADMIN", true);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PaymentService paymentService;

    @MockitoBean
    private PaymentActorResolver paymentActorResolver;

    @Test
    void anonymousCannotAccessCustomerOrAdminPaymentEndpoints() throws Exception {
        mvc.perform(get("/api/v1/orders/1/payment"))
            .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/v1/admin/payments/orders"))
            .andExpect(status().isUnauthorized());

        verifyNoInteractions(paymentService, paymentActorResolver);
    }

    @Test
    void customerCannotAccessAdminPaymentEndpoints() throws Exception {
        mvc.perform(get("/api/v1/admin/payments/orders")
                .with(user("customer@laptopstore.vn").roles("CUSTOMER")))
            .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/admin/payments/transactions")
                .with(user("customer@laptopstore.vn").roles("CUSTOMER"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "receivingAccount": "VCB-123456",
                      "bankReference": "BANK01",
                      "amount": 15000000,
                      "creditedAt": "2026-12-26T03:00:00Z",
                      "content": "LT1042"
                    }
                    """))
            .andExpect(status().isForbidden());

        verifyNoInteractions(paymentService, paymentActorResolver);
    }

    @Test
    void customerCanGetOrderPaymentDetail() throws Exception {
        when(paymentActorResolver.resolve(any(Authentication.class))).thenReturn(CUSTOMER_ACTOR);
        OrderPaymentDetailResponse detail = new OrderPaymentDetailResponse(
            10L,
            "LT1042",
            "PENDING",
            "QR",
            "UNPAID",
            "LT1042",
            15000000L,
            NOW,
            PAY_BY,
            HOLD_UNTIL,
            null,
            new OrderMoneyResponse(15000000L, 0L, 0L, 0L, 0L),
            new BankInfoResponse("Vietcombank", "0123456789", "VCB-123456", "LAPTOP STORE", "19001000"),
            NOW,
            true,
            true,
            true,
            List.of(),
            List.of()
        );
        when(paymentService.getOrderPaymentDetail(10L, CUSTOMER_ACTOR)).thenReturn(detail);

        mvc.perform(get("/api/v1/orders/10/payment")
                .with(user("customer@laptopstore.vn").roles("CUSTOMER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.orderId").value(10))
            .andExpect(jsonPath("$.orderCode").value("LT1042"))
            .andExpect(jsonPath("$.qrVisible").value(true))
            .andExpect(jsonPath("$.canReport").value(true))
            .andExpect(jsonPath("$.canCancelUnpaid").value(true));

        verify(paymentService).getOrderPaymentDetail(10L, CUSTOMER_ACTOR);
    }

    @Test
    void customerCanReportTransfer() throws Exception {
        when(paymentActorResolver.resolve(any(Authentication.class))).thenReturn(CUSTOMER_ACTOR);
        ReportTransferResponse response = new ReportTransferResponse(
            10L,
            "LT1042",
            "PENDING",
            "PENDING_VERIFICATION",
            NOW,
            PAY_BY,
            HOLD_UNTIL,
            false
        );
        when(paymentService.reportTransfer(10L, CUSTOMER_ACTOR)).thenReturn(response);

        mvc.perform(post("/api/v1/orders/10/payment/report")
                .with(user("customer@laptopstore.vn").roles("CUSTOMER"))
                .with(csrf()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.orderId").value(10))
            .andExpect(jsonPath("$.paymentStatus").value("PENDING_VERIFICATION"))
            .andExpect(jsonPath("$.alreadyReported").value(false));

        verify(paymentService).reportTransfer(10L, CUSTOMER_ACTOR);
    }

    @Test
    void customerGetsForbiddenWhenServiceRejectsAccess() throws Exception {
        when(paymentActorResolver.resolve(any(Authentication.class))).thenReturn(CUSTOMER_ACTOR);
        when(paymentService.getOrderPaymentDetail(10L, CUSTOMER_ACTOR))
            .thenThrow(new AppException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền xem đơn hàng này."));

        mvc.perform(get("/api/v1/orders/10/payment")
                .with(user("customer@laptopstore.vn").roles("CUSTOMER")))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.status").value(403))
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void adminCanListQrOrdersAndBankTransactionsWithQueryParams() throws Exception {
        QrOrderQueueItemResponse queueItem = new QrOrderQueueItemResponse(
            10L,
            "LT1042",
            20L,
            "PENDING",
            "PENDING_VERIFICATION",
            "LT1042",
            15000000L,
            NOW,
            PAY_BY,
            HOLD_UNTIL,
            NOW,
            new OrderMoneyResponse(15000000L, 0L, 0L, 0L, 0L),
            List.of()
        );
        when(paymentService.listQrOrdersQueue("PENDING", "PENDING_VERIFICATION"))
            .thenReturn(List.of(queueItem));

        BankTransactionResponse tx = sampleTransaction(1L, "BANK01", "LT1042", BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 0L);
        when(paymentService.listBankTransactions(BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 10L, "LT1042"))
            .thenReturn(List.of(tx));

        mvc.perform(get("/api/v1/admin/payments/orders")
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .param("status", "PENDING")
                .param("paymentStatus", "PENDING_VERIFICATION"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].orderId").value(10))
            .andExpect(jsonPath("$[0].paymentStatus").value("PENDING_VERIFICATION"));

        mvc.perform(get("/api/v1/admin/payments/transactions")
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .param("status", "UNMATCHED")
                .param("refundStatus", "NONE")
                .param("orderId", "10")
                .param("keyword", "LT1042"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(1))
            .andExpect(jsonPath("$[0].bankReference").value("BANK01"))
            .andExpect(jsonPath("$[0].content").value("LT1042"));

        verify(paymentService).listQrOrdersQueue("PENDING", "PENDING_VERIFICATION");
        verify(paymentService).listBankTransactions(BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 10L, "LT1042");
    }

    @Test
    void adminCanRecordBankTransaction() throws Exception {
        when(paymentActorResolver.resolve(any(Authentication.class))).thenReturn(ADMIN_ACTOR);
        BankTransactionResponse created = sampleTransaction(1L, "BANK01", "LT1042", BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 0L);
        when(paymentService.recordBankTransaction(eq(ADMIN_ACTOR.id()), any(RecordBankTransactionRequest.class)))
            .thenReturn(created);

        mvc.perform(post("/api/v1/admin/payments/transactions")
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "receivingAccount": "VCB-123456",
                      "bankReference": "BANK01",
                      "amount": 15000000,
                      "creditedAt": "2026-12-26T03:00:00Z",
                      "content": "LT1042",
                      "note": "Sao ke sang"
                    }
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").value(1))
            .andExpect(jsonPath("$.content").value("LT1042"))
            .andExpect(jsonPath("$.bankReference").value("BANK01"));

        verify(paymentService).recordBankTransaction(
            eq(ADMIN_ACTOR.id()),
            eq(new RecordBankTransactionRequest("VCB-123456", "BANK01", 15000000L, NOW, "LT1042", "Sao ke sang"))
        );
    }

    @Test
    void adminRecordBankTransactionValidationErrorReturnsFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/admin/payments/transactions")
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "receivingAccount": "VCB-123456",
                      "bankReference": "   ",
                      "amount": 0,
                      "creditedAt": "2026-12-26T03:00:00Z",
                      "content": "LT1042"
                    }
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.fieldErrors.bankReference").exists())
            .andExpect(jsonPath("$.fieldErrors.amount").exists());

        verifyNoInteractions(paymentService, paymentActorResolver);
    }

    @Test
    void adminVerifyQrOrderValidatesTransactionIdsAndConfirmsOrder() throws Exception {
        mvc.perform(post("/api/v1/admin/payments/orders/10/verify")
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "transactionIds": []
                    }
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(paymentService, paymentActorResolver);

        when(paymentActorResolver.resolve(any(Authentication.class))).thenReturn(ADMIN_ACTOR);
        VerifyQrOrderResponse verifyResponse = new VerifyQrOrderResponse(
            VerifyQrOutcome.CONFIRMED,
            "Xác nhận đơn hàng đã thanh toán thành công.",
            10L,
            "LT1042",
            "CONFIRMED",
            "PAID",
            15000000L,
            15000000L,
            0L,
            0L,
            new OrderMoneyResponse(15000000L, 15000000L, 0L, 0L, 0L),
            List.of(sampleTransaction(1L, "BANK01", "LT1042", BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L))
        );
        when(paymentService.verifyQrOrder(eq(10L), eq(ADMIN_ACTOR.id()), eq(new VerifyQrOrderRequest(List.of(1L)))))
            .thenReturn(verifyResponse);

        mvc.perform(post("/api/v1/admin/payments/orders/10/verify")
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "transactionIds": [1]
                    }
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outcome").value("CONFIRMED"))
            .andExpect(jsonPath("$.orderId").value(10))
            .andExpect(jsonPath("$.paymentStatus").value("PAID"));

        verify(paymentService).verifyQrOrder(10L, ADMIN_ACTOR.id(), new VerifyQrOrderRequest(List.of(1L)));
    }

    @Test
    void adminCanUpdateRefundAndExpireOverdueOrders() throws Exception {
        when(paymentActorResolver.resolve(any(Authentication.class))).thenReturn(ADMIN_ACTOR);
        BankTransactionResponse refunded = sampleTransaction(
            1L, "BANK01", "LT1042", BankTransactionStatus.VERIFIED, RefundStatus.REFUNDED, 500000L
        );
        UpdateRefundRequest refundRequest = new UpdateRefundRequest(
            RefundStatus.REFUNDED,
            500000L,
            "REF-001",
            "Hoan tien du"
        );
        when(paymentService.updateRefund(1L, ADMIN_ACTOR.id(), refundRequest)).thenReturn(refunded);
        when(paymentService.expireOverdueQrOrders(ADMIN_ACTOR.id()))
            .thenReturn(new ExpireOverdueResponse(2, List.of(11L, 12L)));

        mvc.perform(patch("/api/v1/admin/payments/transactions/1/refund")
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "status": "REFUNDED",
                      "refundAmount": 500000,
                      "refundReference": "REF-001",
                      "note": "Hoan tien du"
                    }
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(1))
            .andExpect(jsonPath("$.refundStatus").value("REFUNDED"))
            .andExpect(jsonPath("$.refundAmount").value(500000));

        mvc.perform(post("/api/v1/admin/payments/expire-overdue")
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .with(csrf()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.expiredCount").value(2))
            .andExpect(jsonPath("$.expiredOrderIds[0]").value(11))
            .andExpect(jsonPath("$.expiredOrderIds[1]").value(12));

        verify(paymentService).updateRefund(1L, ADMIN_ACTOR.id(), refundRequest);
        verify(paymentService).expireOverdueQrOrders(ADMIN_ACTOR.id());
    }

    private static BankTransactionResponse sampleTransaction(
        Long id,
        String bankReference,
        String content,
        BankTransactionStatus status,
        RefundStatus refundStatus,
        Long refundAmount
    ) {
        return new BankTransactionResponse(
            id,
            "VCB-123456",
            bankReference,
            15000000L,
            content,
            NOW,
            status == BankTransactionStatus.VERIFIED ? 10L : null,
            status,
            99L,
            NOW,
            status == BankTransactionStatus.VERIFIED ? 99L : null,
            status == BankTransactionStatus.VERIFIED ? NOW : null,
            refundStatus,
            refundAmount,
            refundStatus == RefundStatus.REFUNDED ? "REF-001" : null,
            refundStatus == RefundStatus.REFUNDED ? 99L : null,
            refundStatus == RefundStatus.REFUNDED ? NOW : null,
            null
        );
    }
}
