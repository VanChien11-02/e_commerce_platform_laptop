package com.laptopstore.payment;

import com.laptopstore.payment.entity.BankTransaction;
import com.laptopstore.payment.entity.BankTransactionStatus;
import com.laptopstore.payment.entity.RefundStatus;
import com.laptopstore.payment.repository.BankTransactionRepository;
import com.laptopstore.payment.service.OrderRefundService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderRefundServiceTest {

    @Mock
    private BankTransactionRepository bankTransactionRepository;

    private OrderRefundService service;

    @BeforeEach
    void setUp() {
        service = new OrderRefundService(bankTransactionRepository);
    }

    @Test
    @SuppressWarnings("unchecked")
    void markOrderTransactionsPendingRefund_upgradesNoneAndPartialPendingButSkipsRefunded() {
        BankTransaction noneTx = tx(1L, 10L, 17_600_000L, BankTransactionStatus.VERIFIED, RefundStatus.NONE, 0L, null);
        BankTransaction partialPendingTx = tx(
            2L,
            10L,
            400_000L,
            BankTransactionStatus.VERIFIED,
            RefundStatus.PENDING,
            100_000L,
            "Thừa 100.000đ"
        );
        BankTransaction refundedTx = tx(
            3L,
            10L,
            50_000L,
            BankTransactionStatus.VERIFIED,
            RefundStatus.REFUNDED,
            50_000L,
            "Đã hoàn trước đó"
        );

        when(bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(10L))
            .thenReturn(List.of(noneTx, partialPendingTx, refundedTx));

        int updatedCount = service.markOrderTransactionsPendingRefund(10L, "Hủy đơn hàng");

        assertThat(updatedCount).isEqualTo(2);

        ArgumentCaptor<List<BankTransaction>> savedCaptor = ArgumentCaptor.forClass(List.class);
        verify(bankTransactionRepository).saveAllAndFlush(savedCaptor.capture());
        assertThat(savedCaptor.getValue()).containsExactly(noneTx, partialPendingTx);

        assertThat(noneTx.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(noneTx.getRefundAmount()).isEqualTo(17_600_000L);
        assertThat(noneTx.getNote()).isEqualTo("Hủy đơn hàng");

        assertThat(partialPendingTx.getRefundStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(partialPendingTx.getRefundAmount()).isEqualTo(400_000L);
        assertThat(partialPendingTx.getNote()).isEqualTo("Thừa 100.000đ · Hủy đơn hàng");

        assertThat(refundedTx.getRefundStatus()).isEqualTo(RefundStatus.REFUNDED);
        assertThat(refundedTx.getRefundAmount()).isEqualTo(50_000L);
        assertThat(refundedTx.getNote()).isEqualTo("Đã hoàn trước đó");
    }

    @Test
    void markOrderTransactionsPendingRefund_skipsUnmatchedAndDoesNotSaveWhenNoUpdates() {
        BankTransaction unmatched = tx(4L, 20L, 500_000L, BankTransactionStatus.UNMATCHED, RefundStatus.NONE, 0L, "Chưa khớp");
        BankTransaction refunded = tx(5L, 20L, 500_000L, BankTransactionStatus.VERIFIED, RefundStatus.REFUNDED, 500_000L, "Đã hoàn");

        when(bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(20L))
            .thenReturn(List.of(unmatched, refunded));

        int updatedCount = service.markOrderTransactionsPendingRefund(20L, "   ");

        assertThat(updatedCount).isZero();
        assertThat(unmatched.getRefundStatus()).isEqualTo(RefundStatus.NONE);
        assertThat(unmatched.getRefundAmount()).isZero();
        assertThat(unmatched.getNote()).isEqualTo("Chưa khớp");
        assertThat(refunded.getRefundStatus()).isEqualTo(RefundStatus.REFUNDED);
        verify(bankTransactionRepository, never()).saveAllAndFlush(anyList());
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
