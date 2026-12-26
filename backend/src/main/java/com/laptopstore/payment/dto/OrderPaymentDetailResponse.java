package com.laptopstore.payment.dto;

import com.laptopstore.payment.entity.BankTransaction;
import com.laptopstore.payment.entity.BankTransactionStatus;
import com.laptopstore.payment.entity.RefundStatus;
import com.laptopstore.payment.port.OrderPaymentDetailView;
import java.time.Instant;
import java.util.List;

public record OrderPaymentDetailResponse(
    Long orderId,
    String orderCode,
    String status,
    String paymentMethod,
    String paymentStatus,
    String transferCode,
    Long totalDue,
    Instant createdAt,
    Instant payBy,
    Instant holdUntil,
    Instant reportedAt,
    OrderMoneyResponse money,
    BankInfoResponse bankInfo,
    Instant serverNow,
    boolean qrVisible,
    boolean canReport,
    boolean canCancelUnpaid,
    List<OrderItemSummary> items,
    List<CustomerMatchedTransactionSummary> matchedTransactions
) {
    public OrderPaymentDetailResponse {
        items = items == null ? List.of() : List.copyOf(items);
        matchedTransactions = matchedTransactions == null ? List.of() : List.copyOf(matchedTransactions);
    }

    public record OrderItemSummary(
        Long id,
        Long variantId,
        String sku,
        String productName,
        Integer quantity,
        Long unitPrice,
        Long lineTotal
    ) {
        public static OrderItemSummary fromView(OrderPaymentDetailView.OrderItemView view) {
            return new OrderItemSummary(
                view.id(),
                view.variantId(),
                view.sku(),
                view.productName(),
                view.quantity(),
                view.unitPrice(),
                view.lineTotal()
            );
        }
    }

    public record CustomerMatchedTransactionSummary(
        Long id,
        String bankReference,
        Long amount,
        String content,
        Instant creditedAt,
        BankTransactionStatus status,
        Instant verifiedAt,
        RefundStatus refundStatus,
        Long refundAmount,
        String refundReference,
        Instant refundedAt,
        String note
    ) {
        public static CustomerMatchedTransactionSummary fromEntity(BankTransaction tx) {
            return new CustomerMatchedTransactionSummary(
                tx.getId(),
                tx.getBankReference(),
                tx.getAmount(),
                tx.getTransferNote(),
                tx.getCreditedAt(),
                tx.getStatus(),
                tx.getVerifiedAt(),
                tx.getRefundStatus(),
                tx.getRefundAmount(),
                tx.getRefundReference(),
                tx.getRefundedAt(),
                tx.getNote()
            );
        }
    }
}
