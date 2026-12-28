package com.laptopstore.payment;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.payment.config.PaymentProperties;
import com.laptopstore.payment.dto.BankTransactionResponse;
import com.laptopstore.payment.dto.ExpireOverdueResponse;
import com.laptopstore.payment.dto.OrderPaymentDetailResponse;
import com.laptopstore.payment.dto.QrOrderQueueItemResponse;
import com.laptopstore.payment.dto.RecordBankTransactionRequest;
import com.laptopstore.payment.dto.ReportTransferResponse;
import com.laptopstore.payment.dto.UpdateRefundRequest;
import com.laptopstore.payment.dto.VerifyQrOrderRequest;
import com.laptopstore.payment.dto.VerifyQrOrderResponse;
import com.laptopstore.payment.dto.VerifyQrOutcome;
import com.laptopstore.payment.entity.BankTransaction;
import com.laptopstore.payment.entity.BankTransactionStatus;
import com.laptopstore.payment.entity.RefundStatus;
import com.laptopstore.payment.port.LockedQrOrder;
import com.laptopstore.payment.port.OrderPaymentDetailView;
import com.laptopstore.payment.port.OrderPaymentPort;
import com.laptopstore.payment.port.PaymentClock;
import com.laptopstore.payment.port.QrOrderQueueItem;
import com.laptopstore.payment.repository.BankTransactionOrderRef;
import com.laptopstore.payment.repository.BankTransactionRepository;
import com.laptopstore.payment.repository.PaymentActor;
import com.laptopstore.payment.scheduler.QrExpiryScheduler;
import com.laptopstore.payment.service.PaymentService;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-26T02:00:00Z");
    private static final Instant PAY_BY = CREATED_AT.plusSeconds(15 * 60);
    private static final Instant HOLD_UNTIL = CREATED_AT.plusSeconds(30 * 60);
    private static final Instant NOW_BEFORE_PAY_BY = CREATED_AT.plusSeconds(5 * 60);
    private static final Instant NOW_BETWEEN_PAY_BY_AND_HOLD = CREATED_AT.plusSeconds(20 * 60);
    private static final Instant NOW_AFTER_HOLD = CREATED_AT.plusSeconds(35 * 60);

    private static final PaymentProperties PROPERTIES = new PaymentProperties(
        "Vietcombank",
        "0123456789",
        "VCB-0123456789",
        "LAPTOP STORE VN",
        "0900000001",
        new PaymentProperties.Scheduler(true, 60_000L)
    );

    private static final PaymentActor OWNER = new PaymentActor(7L, "CUSTOMER");
    private static final PaymentActor OTHER_USER = new PaymentActor(8L, "CUSTOMER");
    private static final PaymentActor ADMIN = new PaymentActor(1L, "ADMIN");

    @Mock
    private PaymentClock paymentClock;

    @Mock
    private OrderPaymentPort orderPaymentPort;

    @Mock
    private BankTransactionRepository bankTransactionRepository;

    @Mock
    private PlatformTransactionManager transactionManager;

    private PaymentService service;

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any(TransactionDefinition.class)))
            .thenAnswer(inv -> new SimpleTransactionStatus());
        service = new PaymentService(
            PROPERTIES,
            paymentClock,
            orderPaymentPort,
            bankTransactionRepository,
            transactionManager
        );
    }

    // --- 1. getOrderPaymentDetail ---

    @Test
    void getOrderPaymentDetail_returns404WhenOrderMissing() {
        when(orderPaymentPort.findOrderPaymentDetail(99L)).thenReturn(Optional.empty());

        assertAppException(() -> service.getOrderPaymentDetail(99L, OWNER), HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND");
    }

    @Test
    void getOrderPaymentDetail_enforcesOwnerOrAdminAccess() {
        OrderPaymentDetailView view = orderDetailView(10L, 7L, "QR", "PENDING", "UNPAID", 20_000_000L, null);
        when(orderPaymentPort.findOrderPaymentDetail(10L)).thenReturn(Optional.of(view));

        assertAppException(() -> service.getOrderPaymentDetail(10L, OTHER_USER), HttpStatus.FORBIDDEN, "FORBIDDEN");

        when(paymentClock.now()).thenReturn(NOW_BEFORE_PAY_BY);
        BankTransaction verified = bankTx(101L, 10L, 5_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L, "ok");
        BankTransaction unmatched = bankTx(102L, 10L, 1_000_000L, BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 0L, "raw");
        when(bankTransactionRepository.findByOrderIdOrderByCreditedAtDescIdDesc(10L))
            .thenReturn(List.of(verified, unmatched));

        OrderPaymentDetailResponse ownerResp = service.getOrderPaymentDetail(10L, OWNER);
        OrderPaymentDetailResponse adminResp = service.getOrderPaymentDetail(10L, ADMIN);

        assertThat(ownerResp.qrVisible()).isTrue();
        assertThat(ownerResp.canReport()).isTrue();
        assertThat(ownerResp.canCancelUnpaid()).isTrue();
        assertThat(ownerResp.serverNow()).isEqualTo(NOW_BEFORE_PAY_BY);
        assertThat(ownerResp.bankInfo().receivingAccount()).isEqualTo("VCB-0123456789");
        assertThat(ownerResp.matchedTransactions()).hasSize(1);
        assertThat(ownerResp.matchedTransactions().getFirst().id()).isEqualTo(101L);
        assertThat(ownerResp.matchedTransactions().getFirst().content()).isEqualTo("LT1010");
        assertThat(adminResp.orderId()).isEqualTo(10L);

        List<String> customerTxFields = Arrays.stream(
            OrderPaymentDetailResponse.CustomerMatchedTransactionSummary.class.getRecordComponents()
        ).map(RecordComponent::getName).toList();
        assertThat(customerTxFields).doesNotContain("recordedBy", "verifiedBy", "refundedBy");
    }

    @Test
    void getOrderPaymentDetail_flagsFalseAtPayByOrWhenReportedOrNonQr() {
        when(paymentClock.now()).thenReturn(PAY_BY);
        when(bankTransactionRepository.findByOrderIdOrderByCreditedAtDescIdDesc(any())).thenReturn(List.of());

        when(orderPaymentPort.findOrderPaymentDetail(10L))
            .thenReturn(Optional.of(orderDetailView(10L, 7L, "QR", "PENDING", "UNPAID", 20_000_000L, null)));
        OrderPaymentDetailResponse atPayBy = service.getOrderPaymentDetail(10L, OWNER);
        assertThat(atPayBy.qrVisible()).isFalse();
        assertThat(atPayBy.canReport()).isFalse();
        assertThat(atPayBy.canCancelUnpaid()).isFalse();

        when(paymentClock.now()).thenReturn(NOW_BEFORE_PAY_BY);
        when(orderPaymentPort.findOrderPaymentDetail(11L))
            .thenReturn(Optional.of(orderDetailView(11L, 7L, "QR", "PENDING", "UNPAID", 20_000_000L, CREATED_AT.plusSeconds(60))));
        OrderPaymentDetailResponse reported = service.getOrderPaymentDetail(11L, OWNER);
        assertThat(reported.qrVisible()).isFalse();
        assertThat(reported.canReport()).isFalse();
        assertThat(reported.canCancelUnpaid()).isFalse();

        when(orderPaymentPort.findOrderPaymentDetail(12L))
            .thenReturn(Optional.of(orderDetailView(12L, 7L, "COD", "PENDING", "UNPAID", 20_000_000L, null)));
        OrderPaymentDetailResponse cod = service.getOrderPaymentDetail(12L, OWNER);
        assertThat(cod.qrVisible()).isFalse();
    }

    // --- 2. reportTransfer ---

    @Test
    void reportTransfer_onlyOwnerCanReport() {
        LockedQrOrder order = lockedOrder(10L, 7L, "PENDING", "QR", "UNPAID", 20_000_000L, null);
        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(order));

        assertAppException(() -> service.reportTransfer(10L, ADMIN), HttpStatus.FORBIDDEN, "FORBIDDEN");
        assertAppException(() -> service.reportTransfer(10L, OTHER_USER), HttpStatus.FORBIDDEN, "FORBIDDEN");
        verify(orderPaymentPort, never()).markReported(any(), any());
    }

    @Test
    void reportTransfer_isIdempotentBetweenPayByAndHoldUntil() {
        Instant reportedAt = CREATED_AT.plusSeconds(120);
        LockedQrOrder order = lockedOrder(10L, 7L, "PENDING", "QR", "PENDING_VERIFICATION", 20_000_000L, reportedAt);
        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(order));
        when(paymentClock.now()).thenReturn(NOW_BETWEEN_PAY_BY_AND_HOLD);

        ReportTransferResponse response = service.reportTransfer(10L, OWNER);

        assertThat(response.alreadyReported()).isTrue();
        assertThat(response.reportedAt()).isEqualTo(reportedAt);
        assertThat(response.payBy()).isEqualTo(PAY_BY);
        assertThat(response.holdUntil()).isEqualTo(HOLD_UNTIL);
        assertThat(response.paymentStatus()).isEqualTo("PENDING_VERIFICATION");
        verify(orderPaymentPort, never()).markReported(any(), any());
    }

    @Test
    void reportTransfer_rejectsAlreadyReportedWhenHoldExpired() {
        Instant reportedAt = CREATED_AT.plusSeconds(120);
        LockedQrOrder order = lockedOrder(10L, 7L, "PENDING", "QR", "PENDING_VERIFICATION", 20_000_000L, reportedAt);
        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(order));
        when(paymentClock.now()).thenReturn(HOLD_UNTIL);

        assertAppException(() -> service.reportTransfer(10L, OWNER), HttpStatus.BAD_REQUEST, "INVALID_QR_STATE");
        verify(orderPaymentPort, never()).markReported(any(), any());
    }

    @Test
    void reportTransfer_rejectsReviewRequiredAndExpiredPayByAndNonQr() {
        when(orderPaymentPort.lockOrderAndVariants(10L))
            .thenReturn(Optional.of(lockedOrder(10L, 7L, "PENDING", "QR", "REVIEW_REQUIRED", 20_000_000L, null)));
        when(paymentClock.now()).thenReturn(NOW_BEFORE_PAY_BY);
        assertAppException(() -> service.reportTransfer(10L, OWNER), HttpStatus.BAD_REQUEST, "INVALID_QR_STATE");

        when(orderPaymentPort.lockOrderAndVariants(11L))
            .thenReturn(Optional.of(lockedOrder(11L, 7L, "PENDING", "QR", "UNPAID", 20_000_000L, null)));
        when(paymentClock.now()).thenReturn(PAY_BY);
        assertAppException(() -> service.reportTransfer(11L, OWNER), HttpStatus.BAD_REQUEST, "QR_PAYBY_EXPIRED");

        when(orderPaymentPort.lockOrderAndVariants(12L))
            .thenReturn(Optional.of(lockedOrder(12L, 7L, "PENDING", "COD", "UNPAID", 20_000_000L, null)));
        assertAppException(() -> service.reportTransfer(12L, OWNER), HttpStatus.BAD_REQUEST, "INVALID_QR_STATE");
    }

    @Test
    void reportTransfer_marksReportedAndReturnsFreshState() {
        LockedQrOrder order = lockedOrder(10L, 7L, "PENDING", "QR", "UNPAID", 20_000_000L, null);
        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(order));
        when(paymentClock.now()).thenReturn(NOW_BEFORE_PAY_BY);

        ReportTransferResponse response = service.reportTransfer(10L, OWNER);

        verify(orderPaymentPort).markReported(10L, NOW_BEFORE_PAY_BY);
        assertThat(response.alreadyReported()).isFalse();
        assertThat(response.paymentStatus()).isEqualTo("PENDING_VERIFICATION");
        assertThat(response.reportedAt()).isEqualTo(NOW_BEFORE_PAY_BY);
    }

    // --- 3. recordBankTransaction ---

    @Test
    void recordBankTransaction_normalizesFieldsAllowsEmptyContentAndRejectsDuplicates() {
        RecordBankTransactionRequest req = new RecordBankTransactionRequest(
            "  VCB-0123456789 ",
            " ft26360abc ",
            20_000_000L,
            NOW_BEFORE_PAY_BY,
            "   ",
            "  sao kê sáng  "
        );
        when(bankTransactionRepository.existsByReceivingAccountAndBankReference("VCB-0123456789", "FT26360ABC"))
            .thenReturn(false);
        when(paymentClock.now()).thenReturn(NOW_BETWEEN_PAY_BY_AND_HOLD);
        when(bankTransactionRepository.saveAndFlush(any(BankTransaction.class))).thenAnswer(inv -> {
            BankTransaction tx = inv.getArgument(0);
            tx.setId(50L);
            return tx;
        });

        BankTransactionResponse resp = service.recordBankTransaction(1L, req);

        assertThat(resp.id()).isEqualTo(50L);
        assertThat(resp.receivingAccount()).isEqualTo("VCB-0123456789");
        assertThat(resp.bankReference()).isEqualTo("FT26360ABC");
        assertThat(resp.content()).isEqualTo("");
        assertThat(resp.note()).isEqualTo("sao kê sáng");
        assertThat(resp.status()).isEqualTo(BankTransactionStatus.UNMATCHED);
        assertThat(resp.refundStatus()).isEqualTo(RefundStatus.NONE);
        assertThat(resp.refundAmount()).isZero();
        assertThat(resp.recordedBy()).isEqualTo(1L);
        assertThat(resp.recordedAt()).isEqualTo(NOW_BETWEEN_PAY_BY_AND_HOLD);

        when(bankTransactionRepository.existsByReceivingAccountAndBankReference("VCB-0123456789", "FT26360ABC"))
            .thenReturn(true);
        assertAppException(() -> service.recordBankTransaction(1L, req), HttpStatus.CONFLICT, "DUPLICATE_BANK_REF");
    }

    @Test
    void recordBankTransaction_rejectsBlankAccountRefAndNonPositiveAmount() {
        assertAppException(
            () -> service.recordBankTransaction(1L, new RecordBankTransactionRequest("  ", "FT1", 100L, NOW_BEFORE_PAY_BY, "x", null)),
            HttpStatus.BAD_REQUEST,
            "INVALID_PARAMETER"
        );
        assertAppException(
            () -> service.recordBankTransaction(1L, new RecordBankTransactionRequest("ACC", "  ", 100L, NOW_BEFORE_PAY_BY, "x", null)),
            HttpStatus.BAD_REQUEST,
            "INVALID_PARAMETER"
        );
        assertAppException(
            () -> service.recordBankTransaction(1L, new RecordBankTransactionRequest("ACC", "FT1", 0L, NOW_BEFORE_PAY_BY, "x", null)),
            HttpStatus.BAD_REQUEST,
            "INVALID_AMOUNT"
        );
    }

    // --- 4. verifyQrOrder ---

    @Test
    void verifyQrOrder_validatesSelectionAndLockOrderAndTxStates() {
        assertAppException(
            () -> service.verifyQrOrder(10L, 1L, new VerifyQrOrderRequest(List.of())),
            HttpStatus.BAD_REQUEST,
            "NO_TX_SELECTED"
        );

        when(orderPaymentPort.lockOrderAndVariants(10L))
            .thenReturn(Optional.of(lockedOrder(10L, 7L, "PENDING", "COD", "UNPAID", 20_000_000L, null)));
        assertAppException(
            () -> service.verifyQrOrder(10L, 1L, new VerifyQrOrderRequest(List.of(101L))),
            HttpStatus.BAD_REQUEST,
            "NOT_QR_ORDER"
        );

        LockedQrOrder qrOrder = lockedOrder(10L, 7L, "PENDING", "QR", "PENDING_VERIFICATION", 20_000_000L, NOW_BEFORE_PAY_BY);
        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(qrOrder));

        when(bankTransactionRepository.findAllByIdsOrOrderIdOrderByIdAscForUpdate(anyList(), eq(10L)))
            .thenReturn(List.of());
        assertAppException(
            () -> service.verifyQrOrder(10L, 1L, new VerifyQrOrderRequest(List.of(101L))),
            HttpStatus.NOT_FOUND,
            "TX_NOT_FOUND"
        );

        BankTransaction refunded = bankTx(101L, null, 1_000_000L, BankTransactionStatus.UNMATCHED, RefundStatus.REFUNDED, 1_000_000L, null);
        when(bankTransactionRepository.findAllByIdsOrOrderIdOrderByIdAscForUpdate(anyList(), eq(10L)))
            .thenReturn(List.of(refunded));
        assertAppException(
            () -> service.verifyQrOrder(10L, 1L, new VerifyQrOrderRequest(List.of(101L))),
            HttpStatus.CONFLICT,
            "TRANSFER_LOCKED"
        );

        BankTransaction alreadyUsed = bankTx(101L, 99L, 1_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L, null);
        when(bankTransactionRepository.findAllByIdsOrOrderIdOrderByIdAscForUpdate(anyList(), eq(10L)))
            .thenReturn(List.of(alreadyUsed));
        assertAppException(
            () -> service.verifyQrOrder(10L, 1L, new VerifyQrOrderRequest(List.of(101L))),
            HttpStatus.CONFLICT,
            "TX_ALREADY_USED"
        );

        BankTransaction refundInProgress = bankTx(101L, null, 1_000_000L, BankTransactionStatus.UNMATCHED, RefundStatus.PENDING, 500_000L, null);
        when(bankTransactionRepository.findAllByIdsOrOrderIdOrderByIdAscForUpdate(anyList(), eq(10L)))
            .thenReturn(List.of(refundInProgress));
        assertAppException(
            () -> service.verifyQrOrder(10L, 1L, new VerifyQrOrderRequest(List.of(101L))),
            HttpStatus.CONFLICT,
            "TX_REFUND_IN_PROGRESS"
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void verifyQrOrder_branch1_expiredLatePayment_expiresOrderAndMarksAllPendingRefund() {
        LockedQrOrder order = lockedOrder(10L, 7L, "PENDING", "QR", "REVIEW_REQUIRED", 20_000_000L, NOW_BEFORE_PAY_BY);
        BankTransaction existingPartial = bankTx(101L, 10L, 5_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L, "đợt 1");
        BankTransaction lateTx = bankTx(102L, null, 15_000_000L, BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 0L, null);

        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(order));
        when(bankTransactionRepository.findAllByIdsOrOrderIdOrderByIdAscForUpdate(List.of(102L), 10L))
            .thenReturn(List.of(existingPartial, lateTx));
        when(paymentClock.now()).thenReturn(HOLD_UNTIL);

        VerifyQrOrderResponse resp = service.verifyQrOrder(10L, 1L, new VerifyQrOrderRequest(List.of(102L, 102L)));

        InOrder inOrder = inOrder(orderPaymentPort, bankTransactionRepository, paymentClock);
        inOrder.verify(orderPaymentPort).lockOrderAndVariants(10L);
        inOrder.verify(bankTransactionRepository).findAllByIdsOrOrderIdOrderByIdAscForUpdate(List.of(102L), 10L);
        inOrder.verify(paymentClock).now();
        inOrder.verify(orderPaymentPort).expireQrOrder(10L, HOLD_UNTIL, 1L, "Hết hạn giữ hàng QR (30 phút)");
        inOrder.verify(bankTransactionRepository).saveAllAndFlush(anyList());

        assertThat(resp.outcome()).isEqualTo(VerifyQrOutcome.EXPIRED_LATE_PAYMENT);
        assertThat(resp.orderStatus()).isEqualTo("CANCELLED");
        assertThat(resp.paymentStatus()).isEqualTo("EXPIRED");
        assertThat(resp.money().received()).isEqualTo(20_000_000L);
        assertThat(resp.money().refundPending()).isEqualTo(20_000_000L);
        assertThat(resp.netMatchedAmount()).isZero();
        assertThat(existingPartial.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(existingPartial.getRefundAmount()).isEqualTo(5_000_000L);
        assertThat(lateTx.getOrderId()).isEqualTo(10L);
        assertThat(lateTx.getStatus()).isEqualTo(BankTransactionStatus.VERIFIED);
        assertThat(lateTx.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(lateTx.getRefundAmount()).isEqualTo(15_000_000L);
        assertThat(lateTx.getNote()).contains("DH1010").contains("hết hạn giữ");
    }

    @Test
    void verifyQrOrder_branch2_cancelledLatePayment_linksPendingRefundWithoutChangingOrder() {
        LockedQrOrder cancelled = lockedOrder(10L, 7L, "CANCELLED", "QR", "EXPIRED", 20_000_000L, null);
        BankTransaction lateTx = bankTx(102L, null, 20_000_000L, BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 0L, null);

        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(cancelled));
        when(bankTransactionRepository.findAllByIdsOrOrderIdOrderByIdAscForUpdate(List.of(102L), 10L))
            .thenReturn(List.of(lateTx));
        when(paymentClock.now()).thenReturn(NOW_AFTER_HOLD);

        VerifyQrOrderResponse resp = service.verifyQrOrder(10L, 1L, new VerifyQrOrderRequest(List.of(102L)));

        assertThat(resp.outcome()).isEqualTo(VerifyQrOutcome.CANCELLED_LATE_PAYMENT);
        assertThat(resp.orderStatus()).isEqualTo("CANCELLED");
        assertThat(resp.paymentStatus()).isEqualTo("EXPIRED");
        assertThat(resp.money().refundPending()).isEqualTo(20_000_000L);
        assertThat(lateTx.getStatus()).isEqualTo(BankTransactionStatus.VERIFIED);
        assertThat(lateTx.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(lateTx.getRefundAmount()).isEqualTo(20_000_000L);
        assertThat(lateTx.getNote()).contains("DH1010").contains("đã hủy");
        verify(orderPaymentPort, never()).expireQrOrder(any(), any(), any(), any());
        verify(orderPaymentPort, never()).confirmQrOrderPaid(any(), any(), any(), any());
    }

    @Test
    void verifyQrOrder_branch3_duplicatePayment_linksPendingRefundWithoutChangingOrder() {
        LockedQrOrder confirmed = lockedOrder(10L, 7L, "CONFIRMED", "QR", "PAID", 20_000_000L, NOW_BEFORE_PAY_BY);
        BankTransaction existingPaid = bankTx(101L, 10L, 20_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L, null);
        BankTransaction dupTx = bankTx(102L, null, 20_000_000L, BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 0L, null);

        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(confirmed));
        when(bankTransactionRepository.findAllByIdsOrOrderIdOrderByIdAscForUpdate(List.of(102L), 10L))
            .thenReturn(List.of(existingPaid, dupTx));
        when(paymentClock.now()).thenReturn(NOW_AFTER_HOLD);

        VerifyQrOrderResponse resp = service.verifyQrOrder(10L, 1L, new VerifyQrOrderRequest(List.of(102L)));

        assertThat(resp.outcome()).isEqualTo(VerifyQrOutcome.DUPLICATE_PAYMENT_PENDING_REFUND);
        assertThat(resp.orderStatus()).isEqualTo("CONFIRMED");
        assertThat(resp.paymentStatus()).isEqualTo("PAID");
        assertThat(resp.money().received()).isEqualTo(40_000_000L);
        assertThat(resp.money().refundPending()).isEqualTo(20_000_000L);
        assertThat(resp.netMatchedAmount()).isEqualTo(20_000_000L);
        assertThat(existingPaid.getRefundStatus()).isEqualTo(RefundStatus.NONE);
        assertThat(dupTx.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(dupTx.getRefundAmount()).isEqualTo(20_000_000L);
        assertThat(dupTx.getNote()).contains("DH1010").contains("Chuyển trùng/chuyển thêm");
        verify(orderPaymentPort, never()).confirmQrOrderPaid(any(), any(), any(), any());
    }

    @Test
    void verifyQrOrder_branch4a_underpaidMarksReviewRequired() {
        LockedQrOrder pending = lockedOrder(10L, 7L, "PENDING", "QR", "PENDING_VERIFICATION", 20_000_000L, NOW_BEFORE_PAY_BY);
        BankTransaction partialTx = bankTx(101L, null, 12_000_000L, BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 0L, null);

        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(pending));
        when(bankTransactionRepository.findAllByIdsOrOrderIdOrderByIdAscForUpdate(List.of(101L), 10L))
            .thenReturn(List.of(partialTx));
        when(paymentClock.now()).thenReturn(NOW_BETWEEN_PAY_BY_AND_HOLD);

        VerifyQrOrderResponse resp = service.verifyQrOrder(10L, 1L, new VerifyQrOrderRequest(List.of(101L)));

        verify(orderPaymentPort).markReviewRequired(10L);
        verify(orderPaymentPort, never()).confirmQrOrderPaid(any(), any(), any(), any());
        assertThat(resp.outcome()).isEqualTo(VerifyQrOutcome.UNDERPAID_REVIEW_REQUIRED);
        assertThat(resp.orderStatus()).isEqualTo("PENDING");
        assertThat(resp.paymentStatus()).isEqualTo("REVIEW_REQUIRED");
        assertThat(resp.netMatchedAmount()).isEqualTo(12_000_000L);
        assertThat(resp.missingAmount()).isEqualTo(8_000_000L);
        assertThat(resp.overpaidAmount()).isZero();
        assertThat(partialTx.getRefundStatus()).isEqualTo(RefundStatus.NONE);
    }

    @Test
    void verifyQrOrder_branch4b_overpaymentAllocatesBackwardsAcrossSelectedTxsAndConfirms() {
        LockedQrOrder pending = lockedOrder(10L, 7L, "PENDING", "QR", "REVIEW_REQUIRED", 20_000_000L, NOW_BEFORE_PAY_BY);
        BankTransaction existing = bankTx(101L, 10L, 12_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L, null);
        BankTransaction firstSelected = bankTx(102L, null, 9_000_000L, BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 0L, null);
        BankTransaction secondSelected = bankTx(103L, null, 3_000_000L, BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 0L, null);
        // 12M + 9M + 3M = 24M => excess = 4M (3M from secondSelected, 1M from firstSelected)

        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(pending));
        when(bankTransactionRepository.findAllByIdsOrOrderIdOrderByIdAscForUpdate(List.of(102L, 103L), 10L))
            .thenReturn(List.of(existing, firstSelected, secondSelected));
        when(paymentClock.now()).thenReturn(NOW_BETWEEN_PAY_BY_AND_HOLD);

        VerifyQrOrderResponse resp = service.verifyQrOrder(10L, 1L, new VerifyQrOrderRequest(List.of(102L, 103L)));

        verify(orderPaymentPort).confirmQrOrderPaid(eq(10L), eq(NOW_BETWEEN_PAY_BY_AND_HOLD), eq(1L), any());
        assertThat(resp.outcome()).isEqualTo(VerifyQrOutcome.CONFIRMED);
        assertThat(resp.orderStatus()).isEqualTo("CONFIRMED");
        assertThat(resp.paymentStatus()).isEqualTo("PAID");
        assertThat(resp.netMatchedAmount()).isEqualTo(20_000_000L);
        assertThat(resp.missingAmount()).isZero();
        assertThat(resp.overpaidAmount()).isEqualTo(4_000_000L);
        assertThat(resp.money().received()).isEqualTo(24_000_000L);
        assertThat(resp.money().refundPending()).isEqualTo(4_000_000L);

        assertThat(existing.getRefundStatus()).isEqualTo(RefundStatus.NONE);
        assertThat(existing.getRefundAmount()).isZero();
        assertThat(secondSelected.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(secondSelected.getRefundAmount()).isEqualTo(3_000_000L);
        assertThat(secondSelected.getNote()).contains("4000000");
        assertThat(firstSelected.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(firstSelected.getRefundAmount()).isEqualTo(1_000_000L);
        assertThat(firstSelected.getNote()).contains("4000000");
    }

    // --- 5. updateRefund ---

    @Test
    void updateRefund_validatesBasicInputBeforeLocking() {
        assertAppException(
            () -> service.updateRefund(101L, 1L, new UpdateRefundRequest(RefundStatus.NONE, 1_000L, null, null)),
            HttpStatus.BAD_REQUEST,
            "INVALID_REFUND_STATUS"
        );
        assertAppException(
            () -> service.updateRefund(101L, 1L, new UpdateRefundRequest(RefundStatus.PENDING, 0L, null, null)),
            HttpStatus.BAD_REQUEST,
            "INVALID_REFUND_AMOUNT"
        );
        assertAppException(
            () -> service.updateRefund(101L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 1_000L, "  ", null)),
            HttpStatus.BAD_REQUEST,
            "REFUND_REF_REQUIRED"
        );
        verifyNoInteractions(orderPaymentPort, bankTransactionRepository);
    }

    @Test
    void updateRefund_enforcesLockOrderAndGuardsAndNeverSetsRefundFieldsOnPending() {
        BankTransaction unlocked = bankTx(102L, 10L, 4_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.PENDING, 4_000_000L, "thừa");
        BankTransaction paid = bankTx(101L, 10L, 20_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L, null);
        LockedQrOrder pendingOrder = lockedOrder(10L, 7L, "PENDING", "QR", "REVIEW_REQUIRED", 20_000_000L, NOW_BEFORE_PAY_BY);

        when(bankTransactionRepository.findOrderRefById(102L))
            .thenReturn(Optional.of(new BankTransactionOrderRef(102L, 10L)));
        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(pendingOrder));
        when(bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(10L)).thenReturn(List.of(paid, unlocked));

        assertAppException(
            () -> service.updateRefund(102L, 1L, new UpdateRefundRequest(RefundStatus.PENDING, 4_000_000L, "ref1", null)),
            HttpStatus.CONFLICT,
            "ORDER_PENDING_REFUND_FORBIDDEN"
        );

        InOrder inOrder = inOrder(orderPaymentPort, bankTransactionRepository);
        inOrder.verify(bankTransactionRepository).findOrderRefById(102L);
        inOrder.verify(orderPaymentPort).lockOrderAndVariants(10L);
        inOrder.verify(bankTransactionRepository).findAllByOrderIdOrderByIdAscForUpdate(10L);
        verify(bankTransactionRepository, never()).findById(any());

        LockedQrOrder confirmedOrder = lockedOrder(10L, 7L, "CONFIRMED", "QR", "PAID", 20_000_000L, NOW_BEFORE_PAY_BY);
        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(confirmedOrder));
        paid.setAmount(18_000_000L); // Total = 22M => max refundable = 2M
        unlocked.setRefundStatus(RefundStatus.PENDING);
        unlocked.setRefundAmount(2_000_000L);
        assertAppException(
            () -> service.updateRefund(102L, 1L, new UpdateRefundRequest(RefundStatus.PENDING, 3_000_000L, null, null)),
            HttpStatus.CONFLICT,
            "REFUND_EXCEEDS_OVERPAYMENT"
        );

        // Pending update must NEVER set refundReference/refundedBy/refundedAt even if provided non-blank
        when(bankTransactionRepository.saveAndFlush(any(BankTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
        BankTransactionResponse pendingResp = service.updateRefund(
            102L,
            1L,
            new UpdateRefundRequest(RefundStatus.PENDING, 2_000_000L, "SHOULD-BE-IGNORED", "Đang kiểm tra")
        );
        assertThat(pendingResp.refundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(pendingResp.refundAmount()).isEqualTo(2_000_000L);
        assertThat(pendingResp.refundReference()).isNull();
        assertThat(pendingResp.refundedBy()).isNull();
        assertThat(pendingResp.refundedAt()).isNull();
        assertThat(pendingResp.note()).contains("Đang kiểm tra");
    }

    @Test
    void updateRefund_rejectsUnderRefundAndShrinkingPendingOnSingleOverpaidTxAndAllowsExactExcess() {
        // Đơn 17.600.000đ, thu 1 khoản 18.000.000đ -> PENDING 400.000đ
        BankTransaction overpaidTx = bankTx(
            101L, 10L, 18_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.PENDING, 400_000L, "Chuyển thừa 400.000đ"
        );
        LockedQrOrder confirmed = lockedOrder(10L, 7L, "CONFIRMED", "QR", "PAID", 17_600_000L, NOW_BEFORE_PAY_BY);

        when(bankTransactionRepository.findOrderRefById(101L))
            .thenReturn(Optional.of(new BankTransactionOrderRef(101L, 10L)));
        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(confirmed));
        when(bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(10L)).thenReturn(List.of(overpaidTx));

        // Chốt thiếu 100.000đ phải bị từ chối và giữ nguyên PENDING 400.000đ
        assertAppException(
            () -> service.updateRefund(101L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 100_000L, "RF-SHORT", "Chốt thiếu")),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        assertThat(overpaidTx.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(overpaidTx.getRefundAmount()).isEqualTo(400_000L);
        assertThat(overpaidTx.getRefundReference()).isNull();

        // Không cho giảm phần đang chờ từ 400.000đ xuống 100.000đ rồi chốt thiếu
        assertAppException(
            () -> service.updateRefund(101L, 1L, new UpdateRefundRequest(RefundStatus.PENDING, 100_000L, null, "Giảm chờ hoàn")),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        assertThat(overpaidTx.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(overpaidTx.getRefundAmount()).isEqualTo(400_000L);

        // Chặn hoàn vượt phần thừa
        assertAppException(
            () -> service.updateRefund(101L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 400_001L, "RF-OVER", null)),
            HttpStatus.CONFLICT,
            "REFUND_EXCEEDS_OVERPAYMENT"
        );
        verify(bankTransactionRepository, never()).saveAndFlush(any());

        // Chốt đúng 400.000đ (chỉ hoàn phần chênh lệch, không bắt hoàn toàn bộ 18.000.000đ) -> thành công
        when(bankTransactionRepository.existsByRefundReference("RF-400K")).thenReturn(false);
        when(paymentClock.now()).thenReturn(NOW_AFTER_HOLD);
        when(bankTransactionRepository.saveAndFlush(any(BankTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        BankTransactionResponse resp = service.updateRefund(
            101L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 400_000L, "rf-400k", "Hoàn đủ phần thừa")
        );
        assertThat(resp.refundStatus()).isEqualTo(RefundStatus.REFUNDED);
        assertThat(resp.refundAmount()).isEqualTo(400_000L);
        assertThat(resp.refundReference()).isEqualTo("RF-400K");
        assertThat(resp.refundedBy()).isEqualTo(1L);
        assertThat(resp.refundedAt()).isEqualTo(NOW_AFTER_HOLD);
    }

    @Test
    void updateRefund_rejectsUnderRefundAcrossMultipleTransactionsOnConfirmedOrder() {
        // Đơn 20.000.000đ, 3 khoản: tx1=12M (NONE), tx2=9M (PENDING 1M), tx3=3M (PENDING 3M) => tổng thừa 4M
        BankTransaction tx1 = bankTx(101L, 10L, 12_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L, null);
        BankTransaction tx2 = bankTx(102L, 10L, 9_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.PENDING, 1_000_000L, "thừa");
        BankTransaction tx3 = bankTx(103L, 10L, 3_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.PENDING, 3_000_000L, "thừa");
        LockedQrOrder confirmed = lockedOrder(10L, 7L, "CONFIRMED", "QR", "PAID", 20_000_000L, NOW_BEFORE_PAY_BY);

        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(confirmed));
        when(bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(10L)).thenReturn(List.of(tx1, tx2, tx3));
        when(paymentClock.now()).thenReturn(NOW_AFTER_HOLD);
        when(bankTransactionRepository.saveAndFlush(any(BankTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        // tx3: chặn giảm PENDING hoặc chốt thiếu 1M, cho chốt đúng 3M
        when(bankTransactionRepository.findOrderRefById(103L))
            .thenReturn(Optional.of(new BankTransactionOrderRef(103L, 10L)));
        assertAppException(
            () -> service.updateRefund(103L, 1L, new UpdateRefundRequest(RefundStatus.PENDING, 1_000_000L, null, null)),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        assertAppException(
            () -> service.updateRefund(103L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 1_000_000L, "RF-M3-BAD", null)),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        assertThat(tx3.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(tx3.getRefundAmount()).isEqualTo(3_000_000L);

        when(bankTransactionRepository.existsByRefundReference("RF-M3")).thenReturn(false);
        BankTransactionResponse tx3Resp = service.updateRefund(
            103L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 3_000_000L, "RF-M3", "Hoàn tx3")
        );
        assertThat(tx3Resp.refundStatus()).isEqualTo(RefundStatus.REFUNDED);
        assertThat(tx3Resp.refundAmount()).isEqualTo(3_000_000L);

        // tx2: chặn giảm PENDING hoặc chốt thiếu 500k, cho chốt đúng 1M
        when(bankTransactionRepository.findOrderRefById(102L))
            .thenReturn(Optional.of(new BankTransactionOrderRef(102L, 10L)));
        assertAppException(
            () -> service.updateRefund(102L, 1L, new UpdateRefundRequest(RefundStatus.PENDING, 500_000L, null, null)),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        assertAppException(
            () -> service.updateRefund(102L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 500_000L, "RF-M2-BAD", null)),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        assertThat(tx2.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(tx2.getRefundAmount()).isEqualTo(1_000_000L);

        when(bankTransactionRepository.existsByRefundReference("RF-M2")).thenReturn(false);
        BankTransactionResponse tx2Resp = service.updateRefund(
            102L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 1_000_000L, "RF-M2", "Hoàn tx2")
        );
        assertThat(tx2Resp.refundStatus()).isEqualTo(RefundStatus.REFUNDED);
        assertThat(tx2Resp.refundAmount()).isEqualTo(1_000_000L);
    }

    @Test
    void updateRefund_rejectsUnderRefundOnNoneOverpaidConfirmedTx() {
        // Trường hợp tx chuyển thừa đang ở NONE (chưa PENDING) vẫn không được chốt thiếu
        BankTransaction noneOverpaid = bankTx(
            104L, 10L, 18_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L, null
        );
        LockedQrOrder confirmed = lockedOrder(10L, 7L, "CONFIRMED", "QR", "PAID", 17_600_000L, NOW_BEFORE_PAY_BY);

        when(bankTransactionRepository.findOrderRefById(104L))
            .thenReturn(Optional.of(new BankTransactionOrderRef(104L, 10L)));
        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(confirmed));
        when(bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(10L)).thenReturn(List.of(noneOverpaid));

        assertAppException(
            () -> service.updateRefund(104L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 100_000L, "RF-N1", null)),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        assertThat(noneOverpaid.getRefundStatus()).isEqualTo(RefundStatus.NONE);
        assertThat(noneOverpaid.getRefundAmount()).isZero();

        when(bankTransactionRepository.existsByRefundReference("RF-N2")).thenReturn(false);
        when(paymentClock.now()).thenReturn(NOW_AFTER_HOLD);
        when(bankTransactionRepository.saveAndFlush(any(BankTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
        BankTransactionResponse resp = service.updateRefund(
            104L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 400_000L, "RF-N2", "Hoàn đúng phần thừa")
        );
        assertThat(resp.refundStatus()).isEqualTo(RefundStatus.REFUNDED);
        assertThat(resp.refundAmount()).isEqualTo(400_000L);
    }

    @Test
    void updateRefund_rejectsUnderRefundOnCancelledOrderAndUnmatchedTransactions() {
        // Đơn đã hủy có 2 khoản thu: phải hoàn đủ từng khoản, không cho giảm PENDING hoặc chốt thiếu
        BankTransaction cTx1 = bankTx(111L, 10L, 10_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.PENDING, 10_000_000L, null);
        BankTransaction cTx2 = bankTx(112L, 10L, 8_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L, null);
        LockedQrOrder cancelled = lockedOrder(10L, 7L, "CANCELLED", "QR", "EXPIRED", 17_600_000L, null);

        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(cancelled));
        when(bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(10L)).thenReturn(List.of(cTx1, cTx2));
        when(paymentClock.now()).thenReturn(NOW_AFTER_HOLD);
        when(bankTransactionRepository.saveAndFlush(any(BankTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        when(bankTransactionRepository.findOrderRefById(111L))
            .thenReturn(Optional.of(new BankTransactionOrderRef(111L, 10L)));
        assertAppException(
            () -> service.updateRefund(111L, 1L, new UpdateRefundRequest(RefundStatus.PENDING, 5_000_000L, null, null)),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        assertAppException(
            () -> service.updateRefund(111L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 5_000_000L, "RF-C1-BAD", null)),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        assertThat(cTx1.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(cTx1.getRefundAmount()).isEqualTo(10_000_000L);

        when(bankTransactionRepository.existsByRefundReference("RF-C1")).thenReturn(false);
        BankTransactionResponse cTx1Resp = service.updateRefund(
            111L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 10_000_000L, "RF-C1", null)
        );
        assertThat(cTx1Resp.refundStatus()).isEqualTo(RefundStatus.REFUNDED);
        assertThat(cTx1Resp.refundAmount()).isEqualTo(10_000_000L);

        when(bankTransactionRepository.findOrderRefById(112L))
            .thenReturn(Optional.of(new BankTransactionOrderRef(112L, 10L)));
        assertAppException(
            () -> service.updateRefund(112L, 1L, new UpdateRefundRequest(RefundStatus.PENDING, 400_000L, null, null)),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        assertAppException(
            () -> service.updateRefund(112L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 400_000L, "RF-C2-BAD", null)),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        when(bankTransactionRepository.existsByRefundReference("RF-C2")).thenReturn(false);
        BankTransactionResponse cTx2Resp = service.updateRefund(
            112L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 8_000_000L, "RF-C2", null)
        );
        assertThat(cTx2Resp.refundStatus()).isEqualTo(RefundStatus.REFUNDED);
        assertThat(cTx2Resp.refundAmount()).isEqualTo(8_000_000L);

        // Giao dịch UNMATCHED: không cho giảm PENDING và không cho chốt thiếu khi REFUNDED
        BankTransaction unmatched = bankTx(113L, null, 250_000L, BankTransactionStatus.UNMATCHED, RefundStatus.PENDING, 250_000L, null);
        when(bankTransactionRepository.findOrderRefById(113L))
            .thenReturn(Optional.of(new BankTransactionOrderRef(113L, null)));
        when(bankTransactionRepository.findByIdForUpdate(113L)).thenReturn(Optional.of(unmatched));
        assertAppException(
            () -> service.updateRefund(113L, 1L, new UpdateRefundRequest(RefundStatus.PENDING, 100_000L, null, null)),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        assertAppException(
            () -> service.updateRefund(113L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 100_000L, "RF-U1-BAD", null)),
            HttpStatus.CONFLICT,
            "REFUND_AMOUNT_INSUFFICIENT"
        );
        assertThat(unmatched.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(unmatched.getRefundAmount()).isEqualTo(250_000L);
    }

    @Test
    void updateRefund_allowsFullRefundOnCancelledAndSetsRefundedFieldsAndChecksDuplicateRef() {
        BankTransaction unlocked = bankTx(101L, 10L, 20_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.PENDING, 20_000_000L, null);
        LockedQrOrder cancelled = lockedOrder(10L, 7L, "CANCELLED", "QR", "EXPIRED", 20_000_000L, null);

        when(bankTransactionRepository.findOrderRefById(101L))
            .thenReturn(Optional.of(new BankTransactionOrderRef(101L, 10L)));
        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(cancelled));
        when(bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(10L)).thenReturn(List.of(unlocked));
        when(bankTransactionRepository.existsByRefundReference("REF-999")).thenReturn(true);

        assertAppException(
            () -> service.updateRefund(101L, 1L, new UpdateRefundRequest(RefundStatus.REFUNDED, 20_000_000L, " ref-999 ", null)),
            HttpStatus.CONFLICT,
            "DUPLICATE_REFUND_REF"
        );

        when(bankTransactionRepository.existsByRefundReference("REF-999")).thenReturn(false);
        when(paymentClock.now()).thenReturn(NOW_AFTER_HOLD);
        when(bankTransactionRepository.saveAndFlush(any(BankTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        BankTransactionResponse resp = service.updateRefund(
            101L,
            1L,
            new UpdateRefundRequest(RefundStatus.REFUNDED, 20_000_000L, " ref-999 ", "Đã hoàn")
        );

        assertThat(resp.refundStatus()).isEqualTo(RefundStatus.REFUNDED);
        assertThat(resp.refundAmount()).isEqualTo(20_000_000L);
        assertThat(resp.refundReference()).isEqualTo("REF-999");
        assertThat(resp.refundedBy()).isEqualTo(1L);
        assertThat(resp.refundedAt()).isEqualTo(NOW_AFTER_HOLD);
        assertThat(resp.note()).isEqualTo("Đã hoàn");
    }

    @Test
    void updateRefund_rejectsConcurrentOrderLinkOnUnmatchedTxAndLockedRefundedTx() {
        BankTransaction concurrentlyLinked = bankTx(201L, 10L, 5_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L, null);

        when(bankTransactionRepository.findOrderRefById(201L))
            .thenReturn(Optional.of(new BankTransactionOrderRef(201L, null)));
        when(bankTransactionRepository.findByIdForUpdate(201L)).thenReturn(Optional.of(concurrentlyLinked));

        assertAppException(
            () -> service.updateRefund(201L, 1L, new UpdateRefundRequest(RefundStatus.PENDING, 1_000_000L, null, null)),
            HttpStatus.CONFLICT,
            "DATA_CONFLICT"
        );
        verify(bankTransactionRepository, never()).findById(any());

        BankTransaction alreadyRefunded = bankTx(202L, null, 5_000_000L, BankTransactionStatus.UNMATCHED, RefundStatus.REFUNDED, 5_000_000L, null);
        when(bankTransactionRepository.findOrderRefById(202L))
            .thenReturn(Optional.of(new BankTransactionOrderRef(202L, null)));
        when(bankTransactionRepository.findByIdForUpdate(202L)).thenReturn(Optional.of(alreadyRefunded));

        assertAppException(
            () -> service.updateRefund(202L, 1L, new UpdateRefundRequest(RefundStatus.PENDING, 1_000_000L, null, null)),
            HttpStatus.CONFLICT,
            "TRANSFER_LOCKED"
        );

        when(bankTransactionRepository.findOrderRefById(999L)).thenReturn(Optional.empty());
        assertAppException(
            () -> service.updateRefund(999L, 1L, new UpdateRefundRequest(RefundStatus.PENDING, 1_000_000L, null, null)),
            HttpStatus.NOT_FOUND,
            "TX_NOT_FOUND"
        );
    }

    // --- 6. expireOverdueQrOrders ---

    @Test
    void expireOverdueQrOrders_isNotOuterTransactionalAndIsolatesPerOrderInRequiresNew() throws NoSuchMethodException {
        assertThat(
            PaymentService.class.getMethod("expireOverdueQrOrders", Long.class).isAnnotationPresent(Transactional.class)
        ).isFalse();

        List<TransactionDefinition> defs = new ArrayList<>();
        AtomicInteger commits = new AtomicInteger();
        AtomicInteger rollbacks = new AtomicInteger();
        when(transactionManager.getTransaction(any(TransactionDefinition.class))).thenAnswer(inv -> {
            defs.add(inv.getArgument(0));
            return new SimpleTransactionStatus();
        });
        org.mockito.Mockito.doAnswer(inv -> {
            commits.incrementAndGet();
            return null;
        }).when(transactionManager).commit(any(TransactionStatus.class));
        org.mockito.Mockito.doAnswer(inv -> {
            rollbacks.incrementAndGet();
            return null;
        }).when(transactionManager).rollback(any(TransactionStatus.class));

        when(paymentClock.now()).thenReturn(NOW_AFTER_HOLD);
        when(orderPaymentPort.findOverduePendingQrOrderIds(NOW_AFTER_HOLD)).thenReturn(List.of(10L, 11L, 12L, 13L));

        // 10: skipped (locked by another worker)
        when(orderPaymentPort.tryLockOverdueQrOrderAndVariants(10L)).thenReturn(Optional.empty());
        // 11: throws error inside its own transaction
        when(orderPaymentPort.tryLockOverdueQrOrderAndVariants(11L)).thenThrow(new RuntimeException("boom"));
        // 12: no longer overdue after lock
        when(orderPaymentPort.tryLockOverdueQrOrderAndVariants(12L)).thenReturn(Optional.of(
            new LockedQrOrder(12L, "DH1012", 7L, "PENDING", "QR", "UNPAID", 20_000_000L, "LT1012", CREATED_AT, PAY_BY, NOW_AFTER_HOLD.plusSeconds(1), null)
        ));
        // 13: actually overdue with one partial VERIFIED tx
        LockedQrOrder overdue = lockedOrder(13L, 7L, "PENDING", "QR", "REVIEW_REQUIRED", 20_000_000L, NOW_BEFORE_PAY_BY);
        BankTransaction partialTx = bankTx(301L, 13L, 4_000_000L, BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L, null);
        when(orderPaymentPort.tryLockOverdueQrOrderAndVariants(13L)).thenReturn(Optional.of(overdue));
        when(bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(13L)).thenReturn(List.of(partialTx));

        ExpireOverdueResponse resp = service.expireOverdueQrOrders(null);

        assertThat(resp.expiredCount()).isEqualTo(1);
        assertThat(resp.expiredOrderIds()).containsExactly(13L);
        assertThat(partialTx.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(partialTx.getRefundAmount()).isEqualTo(4_000_000L);
        verify(orderPaymentPort).expireQrOrder(13L, NOW_AFTER_HOLD, null, "Hết hạn giữ hàng QR (30 phút)");
        assertThat(defs).hasSize(4).allSatisfy(def -> {
            assertThat(def.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            assertThat(def.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
        });
        assertThat(rollbacks.get()).isEqualTo(1);
        assertThat(commits.get()).isEqualTo(3);
    }

    // --- 7. listQrOrdersQueue, listBankTransactions & QrExpiryScheduler ---

    @Test
    void listAndScheduler_delegateCleanly() throws NoSuchMethodException {
        OrderPaymentDetailView.OrderMoneyView money = new OrderPaymentDetailView.OrderMoneyView(20_000_000L, 0L, 0L, 0L, 0L);
        OrderPaymentDetailView.OrderItemView item = new OrderPaymentDetailView.OrderItemView(1L, 2L, "SKU-1", "Laptop", 1, 20_000_000L, 20_000_000L);
        QrOrderQueueItem queueItem = new QrOrderQueueItem(
            10L, "DH1010", 7L, "PENDING", "UNPAID", "LT1010", 20_000_000L, CREATED_AT, PAY_BY, HOLD_UNTIL, null, money, List.of(item)
        );
        when(orderPaymentPort.listQrOrdersQueue("PENDING", "UNPAID")).thenReturn(List.of(queueItem));

        List<QrOrderQueueItemResponse> queue = service.listQrOrdersQueue("PENDING", "UNPAID");
        assertThat(queue).hasSize(1);
        assertThat(queue.getFirst().orderId()).isEqualTo(10L);
        assertThat(queue.getFirst().items()).hasSize(1);

        BankTransaction tx = bankTx(50L, null, 1_000_000L, BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 0L, "note");
        when(bankTransactionRepository.search(BankTransactionStatus.UNMATCHED, RefundStatus.NONE, null, "LT1010"))
            .thenReturn(List.of(tx));
        List<BankTransactionResponse> txs = service.listBankTransactions(
            BankTransactionStatus.UNMATCHED, RefundStatus.NONE, null, "LT1010"
        );
        assertThat(txs).hasSize(1);
        assertThat(txs.getFirst().content()).isEqualTo("LT1010");

        PaymentService mockService = mock(PaymentService.class);
        when(mockService.expireOverdueQrOrders(null)).thenReturn(new ExpireOverdueResponse(0, List.of()));
        QrExpiryScheduler scheduler = new QrExpiryScheduler(mockService);
        scheduler.sweepOverdueQrOrders();
        verify(mockService).expireOverdueQrOrders(null);

        Scheduled scheduled = QrExpiryScheduler.class.getMethod("sweepOverdueQrOrders").getAnnotation(Scheduled.class);
        assertThat(scheduled).isNotNull();
        assertThat(scheduled.fixedDelayString()).isEqualTo("${app.payment.scheduler.fixed-delay-ms:60000}");
    }

    private static void assertAppException(Runnable action, HttpStatus status, String code) {
        assertThatThrownBy(action::run)
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.errorCode().status()).isEqualTo(status);
                assertThat(appEx.errorCode().code()).isEqualTo(code);
            });
    }

    private static OrderPaymentDetailView orderDetailView(
        Long orderId,
        Long userId,
        String paymentMethod,
        String status,
        String paymentStatus,
        Long totalDue,
        Instant reportedAt
    ) {
        return new OrderPaymentDetailView(
            orderId,
            "DH10" + orderId,
            userId,
            status,
            paymentMethod,
            paymentStatus,
            "QR".equals(paymentMethod) ? "LT10" + orderId : null,
            totalDue,
            CREATED_AT,
            "QR".equals(paymentMethod) ? PAY_BY : null,
            "QR".equals(paymentMethod) ? HOLD_UNTIL : null,
            reportedAt,
            null,
            null,
            new OrderPaymentDetailView.OrderMoneyView(totalDue, 0L, 0L, 0L, 0L),
            List.of(new OrderPaymentDetailView.OrderItemView(1L, 2L, "SKU-1", "Laptop", 1, totalDue, totalDue))
        );
    }

    private static LockedQrOrder lockedOrder(
        Long orderId,
        Long userId,
        String status,
        String paymentMethod,
        String paymentStatus,
        Long totalDue,
        Instant reportedAt
    ) {
        return new LockedQrOrder(
            orderId,
            "DH10" + orderId,
            userId,
            status,
            paymentMethod,
            paymentStatus,
            totalDue,
            "QR".equals(paymentMethod) ? "LT10" + orderId : null,
            CREATED_AT,
            "QR".equals(paymentMethod) ? PAY_BY : null,
            "QR".equals(paymentMethod) ? HOLD_UNTIL : null,
            reportedAt
        );
    }

    private static BankTransaction bankTx(
        Long id,
        Long orderId,
        Long amount,
        BankTransactionStatus status,
        RefundStatus refundStatus,
        Long refundAmount,
        String note
    ) {
        BankTransaction tx = new BankTransaction();
        tx.setId(id);
        tx.setReceivingAccount("VCB-0123456789");
        tx.setBankReference("FT" + id);
        tx.setAmount(amount);
        tx.setTransferNote("LT1010");
        tx.setCreditedAt(CREATED_AT.plusSeconds(id));
        tx.setRecordedBy(1L);
        tx.setRecordedAt(CREATED_AT.plusSeconds(id));
        tx.setOrderId(orderId);
        tx.setStatus(status);
        tx.setRefundStatus(refundStatus);
        tx.setRefundAmount(refundAmount);
        tx.setNote(note);
        return tx;
    }
}
