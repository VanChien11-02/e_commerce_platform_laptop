package com.laptopstore.order.dto;

public record OrderMoneySummary(
    long totalDue,
    long received,
    long refundPending,
    long refunded,
    long collectOnDelivery
) {
}
