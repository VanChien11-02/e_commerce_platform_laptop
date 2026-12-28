package com.laptopstore.payment.dto;

import com.laptopstore.payment.entity.BankTransaction;
import com.laptopstore.payment.entity.BankTransactionStatus;
import com.laptopstore.payment.entity.RefundStatus;
import java.time.Instant;

public record BankTransactionResponse(
    Long id,
    String receivingAccount,
    String bankReference,
    Long amount,
    String content,
    Instant creditedAt,
    Long orderId,
    BankTransactionStatus status,
    Long recordedBy,
    Instant recordedAt,
    Long verifiedBy,
    Instant verifiedAt,
    RefundStatus refundStatus,
    Long refundAmount,
    String refundReference,
    Long refundedBy,
    Instant refundedAt,
    String note
) {
    public static BankTransactionResponse fromEntity(BankTransaction tx) {
        return new BankTransactionResponse(
            tx.getId(),
            tx.getReceivingAccount(),
            tx.getBankReference(),
            tx.getAmount(),
            tx.getTransferNote(),
            tx.getCreditedAt(),
            tx.getOrderId(),
            tx.getStatus(),
            tx.getRecordedBy(),
            tx.getRecordedAt(),
            tx.getVerifiedBy(),
            tx.getVerifiedAt(),
            tx.getRefundStatus(),
            tx.getRefundAmount(),
            tx.getRefundReference(),
            tx.getRefundedBy(),
            tx.getRefundedAt(),
            tx.getNote()
        );
    }
}
