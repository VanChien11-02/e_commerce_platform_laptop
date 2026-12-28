package com.laptopstore.payment;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.payment.entity.BankTransaction;
import com.laptopstore.payment.entity.BankTransactionStatus;
import com.laptopstore.payment.entity.RefundStatus;
import com.laptopstore.payment.port.LockedQrOrder;
import com.laptopstore.payment.port.OrderPaymentPort;
import com.laptopstore.payment.port.PaymentClock;
import com.laptopstore.payment.port.QrSessionTerms;
import com.laptopstore.payment.repository.BankTransactionRepository;
import com.laptopstore.payment.service.QrPaymentPolicyService;
import java.time.Instant;
import java.util.ArrayList;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QrPaymentPolicyServiceTest {

    @Mock
    private PaymentClock paymentClock;

    @Mock
    private OrderPaymentPort orderPaymentPort;

    @Mock
    private BankTransactionRepository bankTransactionRepository;

    @Mock
    private PlatformTransactionManager transactionManager;

    private QrPaymentPolicyService service;

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any(TransactionDefinition.class)))
            .thenAnswer(inv -> new SimpleTransactionStatus());
        service = new QrPaymentPolicyService(
            paymentClock,
            orderPaymentPort,
            bankTransactionRepository,
            transactionManager
        );
    }

    @Test
    void assertWithinQrHours_boundaryTimes() {
        Instant beforeOpen = Instant.parse("2026-12-26T00:59:59Z"); // 07:59:59 VN
        Instant atOpen = Instant.parse("2026-12-26T01:00:00Z");     // 08:00:00 VN
        Instant beforeClose = Instant.parse("2026-12-26T13:29:59Z"); // 20:29:59 VN
        Instant atClose = Instant.parse("2026-12-26T13:30:00Z");     // 20:30:00 VN

        assertThatThrownBy(() -> service.assertWithinQrHours(beforeOpen))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.errorCode().status()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(appEx.errorCode().code()).isEqualTo("QR_OUTSIDE_HOURS");
            });

        assertThatCode(() -> service.assertWithinQrHours(atOpen)).doesNotThrowAnyException();
        assertThatCode(() -> service.assertWithinQrHours(beforeClose)).doesNotThrowAnyException();

        assertThatThrownBy(() -> service.assertWithinQrHours(atClose))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.errorCode().status()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(appEx.errorCode().code()).isEqualTo("QR_OUTSIDE_HOURS");
            });
    }

    @Test
    void prepareBeforeStockLock_isNotAnnotatedTransactionalAndUsesRequiresNewReadCommitted() throws NoSuchMethodException {
        assertThat(
            QrPaymentPolicyService.class.getMethod("prepareBeforeStockLock", Long.class)
                .isAnnotationPresent(Transactional.class)
        ).isFalse();
        assertThat(
            QrPaymentPolicyService.class.getMethod("issueTermsAfterStockLock", String.class)
                .isAnnotationPresent(Transactional.class)
        ).isTrue();

        List<TransactionDefinition> defs = new ArrayList<>();
        AtomicInteger commits = new AtomicInteger();
        AtomicInteger rollbacks = new AtomicInteger();
        when(transactionManager.getTransaction(any(TransactionDefinition.class))).thenAnswer(inv -> {
            defs.add(inv.getArgument(0));
            return new SimpleTransactionStatus();
        });
        doAnswer(inv -> {
            commits.incrementAndGet();
            return null;
        }).when(transactionManager).commit(any(TransactionStatus.class));
        doAnswer(inv -> {
            rollbacks.incrementAndGet();
            return null;
        }).when(transactionManager).rollback(any(TransactionStatus.class));

        Instant dbNow = Instant.parse("2026-12-26T03:00:00Z");
        when(paymentClock.now()).thenReturn(dbNow);
        when(orderPaymentPort.findPendingQrOrderIdByUser(7L)).thenReturn(Optional.empty());

        service.prepareBeforeStockLock(7L);

        assertThat(defs).hasSize(1).allSatisfy(def -> {
            assertThat(def.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            assertThat(def.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
        });
        assertThat(commits.get()).isEqualTo(1);
        assertThat(rollbacks.get()).isZero();

        LockedQrOrder active = new LockedQrOrder(
            14L,
            "DH1014",
            7L,
            "PENDING",
            "QR",
            "UNPAID",
            20_000_000L,
            "LT1014",
            Instant.parse("2026-12-26T02:50:00Z"),
            Instant.parse("2026-12-26T03:05:00Z"),
            Instant.parse("2026-12-26T03:20:00Z"),
            null
        );
        when(paymentClock.now()).thenReturn(dbNow, dbNow);
        when(orderPaymentPort.findPendingQrOrderIdByUser(7L)).thenReturn(Optional.of(14L));
        when(orderPaymentPort.lockOrderAndVariants(14L)).thenReturn(Optional.of(active));

        assertThatThrownBy(() -> service.prepareBeforeStockLock(7L))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode().code()).isEqualTo("PENDING_QR_EXISTS"));

        assertThat(defs).hasSize(2).allSatisfy(def -> {
            assertThat(def.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            assertThat(def.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
        });
        assertThat(commits.get()).isEqualTo(1);
        assertThat(rollbacks.get()).isEqualTo(1);
    }

    @Test
    void prepareBeforeStockLock_rejectsOutsideQrHoursBeforeQueryingOrders() {
        when(paymentClock.now()).thenReturn(Instant.parse("2026-12-26T00:59:59Z")); // 07:59:59 VN

        assertThatThrownBy(() -> service.prepareBeforeStockLock(7L))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.errorCode().status()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(appEx.errorCode().code()).isEqualTo("QR_OUTSIDE_HOURS");
            });

        verifyNoInteractions(orderPaymentPort, bankTransactionRepository, transactionManager);
    }

    @Test
    @SuppressWarnings("unchecked")
    void prepareBeforeStockLock_closesOverdueOrderAndMarksPartialPaymentsPendingRefund() {
        Instant dbNow = Instant.parse("2026-12-26T03:00:00Z"); // 10:00:00 VN
        LockedQrOrder overdue = new LockedQrOrder(
            10L,
            "DH1010",
            7L,
            "PENDING",
            "QR",
            "UNPAID",
            20_000_000L,
            "LT1010",
            Instant.parse("2026-12-26T02:30:00Z"),
            Instant.parse("2026-12-26T02:45:00Z"),
            dbNow, // holdUntil == dbNow => overdue
            null
        );
        BankTransaction partialTx = verifiedTx(101L, 10L, 5_000_000L, RefundStatus.NONE, 0L, "Chuyển đợt 1");

        BankTransaction alreadyPending = verifiedTx(102L, 10L, 2_000_000L, RefundStatus.PENDING, 2_000_000L, "Đã chờ hoàn");
        BankTransaction unmatched = tx(103L, 10L, 1_000_000L, BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 0L, null);

        when(paymentClock.now()).thenReturn(dbNow, dbNow);
        when(orderPaymentPort.findPendingQrOrderIdByUser(7L)).thenReturn(Optional.of(10L));
        when(orderPaymentPort.lockOrderAndVariants(10L)).thenReturn(Optional.of(overdue));
        when(bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(10L))
            .thenReturn(List.of(partialTx, alreadyPending, unmatched));

        assertThatCode(() -> service.prepareBeforeStockLock(7L)).doesNotThrowAnyException();

        ArgumentCaptor<List<BankTransaction>> savedCaptor = ArgumentCaptor.forClass(List.class);
        InOrder inOrder = inOrder(orderPaymentPort, bankTransactionRepository);
        inOrder.verify(orderPaymentPort).findPendingQrOrderIdByUser(7L);
        inOrder.verify(orderPaymentPort).lockOrderAndVariants(10L);
        inOrder.verify(bankTransactionRepository).findAllByOrderIdOrderByIdAscForUpdate(10L);
        inOrder.verify(bankTransactionRepository).saveAll(savedCaptor.capture());
        inOrder.verify(orderPaymentPort).expireQrOrder(
            eq(10L),
            eq(dbNow),
            eq(null),
            eq("Hết hạn giữ hàng QR (30 phút)")
        );

        assertThat(savedCaptor.getValue()).containsExactly(partialTx);
        assertThat(partialTx.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(partialTx.getRefundAmount()).isEqualTo(5_000_000L);
        assertThat(partialTx.getNote())
            .isEqualTo("Chuyển đợt 1 · Đơn QR hết hạn giữ 30 phút — chờ hoàn thủ công");
        assertThat(alreadyPending.getNote()).isEqualTo("Đã chờ hoàn");
        assertThat(unmatched.getRefundStatus()).isEqualTo(RefundStatus.NONE);
    }

    @Test
    void prepareBeforeStockLock_rejectsActivePendingQrOrder() {
        Instant dbNow = Instant.parse("2026-12-26T03:00:00Z"); // 10:00:00 VN
        LockedQrOrder active = new LockedQrOrder(
            11L,
            "DH1011",
            7L,
            "PENDING",
            "QR",
            "PENDING_VERIFICATION",
            20_000_000L,
            "LT1011",
            Instant.parse("2026-12-26T02:50:00Z"),
            Instant.parse("2026-12-26T03:05:00Z"),
            Instant.parse("2026-12-26T03:20:00Z"), // holdUntil > dbNow
            Instant.parse("2026-12-26T02:55:00Z")
        );

        when(paymentClock.now()).thenReturn(dbNow, dbNow);
        when(orderPaymentPort.findPendingQrOrderIdByUser(7L)).thenReturn(Optional.of(11L));
        when(orderPaymentPort.lockOrderAndVariants(11L)).thenReturn(Optional.of(active));

        assertThatThrownBy(() -> service.prepareBeforeStockLock(7L))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(appEx.errorCode().code()).isEqualTo("PENDING_QR_EXISTS");
            });

        verifyNoInteractions(bankTransactionRepository);
        verify(orderPaymentPort, never()).expireQrOrder(any(), any(), any(), any());
    }

    @Test
    void prepareBeforeStockLock_returnsCleanlyWhenOrderNoLongerPendingQrAfterLock() {
        Instant dbNow = Instant.parse("2026-12-26T03:00:00Z");
        LockedQrOrder confirmed = new LockedQrOrder(
            12L,
            "DH1012",
            7L,
            "CONFIRMED",
            "QR",
            "PAID",
            20_000_000L,
            "LT1012",
            Instant.parse("2026-12-26T02:50:00Z"),
            Instant.parse("2026-12-26T03:05:00Z"),
            Instant.parse("2026-12-26T03:20:00Z"),
            Instant.parse("2026-12-26T02:55:00Z")
        );

        when(paymentClock.now()).thenReturn(dbNow);
        when(orderPaymentPort.findPendingQrOrderIdByUser(7L)).thenReturn(Optional.of(12L));
        when(orderPaymentPort.lockOrderAndVariants(12L)).thenReturn(Optional.of(confirmed));

        assertThatCode(() -> service.prepareBeforeStockLock(7L)).doesNotThrowAnyException();

        verifyNoInteractions(bankTransactionRepository);
        verify(orderPaymentPort, never()).expireQrOrder(any(), any(), any(), any());
    }

    @Test
    void prepareBeforeStockLock_expiresOverdueOrderWithoutTransactionsWithoutCallingSaveAll() {
        Instant dbNow = Instant.parse("2026-12-26T03:00:00Z");
        LockedQrOrder overdue = new LockedQrOrder(
            13L,
            "DH1013",
            7L,
            "PENDING",
            "QR",
            "UNPAID",
            20_000_000L,
            "LT1013",
            Instant.parse("2026-12-26T02:20:00Z"),
            Instant.parse("2026-12-26T02:35:00Z"),
            Instant.parse("2026-12-26T02:50:00Z"),
            null
        );

        when(paymentClock.now()).thenReturn(dbNow, dbNow);
        when(orderPaymentPort.findPendingQrOrderIdByUser(7L)).thenReturn(Optional.of(13L));
        when(orderPaymentPort.lockOrderAndVariants(13L)).thenReturn(Optional.of(overdue));
        when(bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(13L)).thenReturn(List.of());

        service.prepareBeforeStockLock(7L);

        verify(bankTransactionRepository, never()).saveAll(anyList());
        verify(orderPaymentPort).expireQrOrder(13L, dbNow, null, "Hết hạn giữ hàng QR (30 phút)");
    }

    @Test
    void issueTermsAfterStockLock_computesExact15mAnd30mAndUniqueTransferCode() {
        Instant dbNow = Instant.parse("2026-12-26T02:00:00Z"); // 09:00:00 VN
        when(paymentClock.now()).thenReturn(dbNow);
        when(orderPaymentPort.existsTransferCode("LT1042")).thenReturn(false);

        QrSessionTerms terms = service.issueTermsAfterStockLock("DH1042");

        assertThat(terms.createdAt()).isEqualTo(dbNow);
        assertThat(terms.payBy()).isEqualTo(dbNow.plusSeconds(15 * 60));
        assertThat(terms.holdUntil()).isEqualTo(dbNow.plusSeconds(30 * 60));
        assertThat(terms.transferCode()).isEqualTo("LT1042");

        when(orderPaymentPort.existsTransferCode("LT1042")).thenReturn(true);
        when(orderPaymentPort.existsTransferCode(org.mockito.ArgumentMatchers.argThat(code -> !"LT1042".equals(code))))
            .thenReturn(false);

        QrSessionTerms collidedTerms = service.issueTermsAfterStockLock("DH1042");
        assertThat(collidedTerms.transferCode())
            .isNotEqualTo("LT1042")
            .startsWith("LT1042")
            .matches("^[A-Z0-9]{1,32}$");

        when(paymentClock.now()).thenReturn(Instant.parse("2026-12-26T13:30:00Z")); // 20:30:00 VN
        assertThatThrownBy(() -> service.issueTermsAfterStockLock("DH1042"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.errorCode().status()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(appEx.errorCode().code()).isEqualTo("QR_OUTSIDE_HOURS");
            });
    }

    @Test
    void issueTermsAfterStockLock_truncatesLongOrderCodeToFit32CharsEvenOnCollision() {
        Instant dbNow = Instant.parse("2026-12-26T02:00:00Z");
        String longCode = "dh-" + "A1B2C3D4E5".repeat(4);
        when(paymentClock.now()).thenReturn(dbNow);
        when(orderPaymentPort.existsTransferCode(any())).thenAnswer(inv -> {
            String candidate = inv.getArgument(0);
            return candidate.equals("LT" + "A1B2C3D4E5".repeat(3));
        });

        QrSessionTerms terms = service.issueTermsAfterStockLock(longCode);

        assertThat(terms.transferCode())
            .startsWith("LT")
            .hasSize(32)
            .matches("^[A-Z0-9]{1,32}$");
    }

    private static BankTransaction verifiedTx(
        Long id,
        Long orderId,
        Long amount,
        RefundStatus refundStatus,
        Long refundAmount,
        String note
    ) {
        return tx(id, orderId, amount, BankTransactionStatus.VERIFIED, refundStatus, refundAmount, note);
    }

    private static BankTransaction tx(
        Long id,
        Long orderId,
        Long amount,
        BankTransactionStatus status,
        RefundStatus refundStatus,
        Long refundAmount,
        String note
    ) {
        BankTransaction transaction = new BankTransaction();
        transaction.setId(id);
        transaction.setOrderId(orderId);
        transaction.setAmount(amount);
        transaction.setStatus(status);
        transaction.setRefundStatus(refundStatus);
        transaction.setRefundAmount(refundAmount);
        transaction.setNote(note);
        return transaction;
    }
}
