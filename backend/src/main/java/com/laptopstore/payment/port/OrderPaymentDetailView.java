package com.laptopstore.payment.port;

import java.time.Instant;
import java.util.List;

public record OrderPaymentDetailView(
    Long orderId,
    String orderCode,
    Long userId,
    String status,
    String paymentMethod,
    String paymentStatus,
    String transferCode,
    Long totalDue,
    Instant createdAt,
    Instant payBy,
    Instant holdUntil,
    Instant reportedAt,
    Instant paidAt,
    String cancelReason,
    OrderMoneyView money,
    List<OrderItemView> items
) {
    public OrderPaymentDetailView {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record OrderMoneyView(
        Long totalDue,
        Long received,
        Long refundPending,
        Long refunded,
        Long collectOnDelivery
    ) {
    }

    public record OrderItemView(
        Long id,
        Long variantId,
        String sku,
        String productName,
        Integer quantity,
        Long unitPrice,
        Long lineTotal
    ) {
    }
}
