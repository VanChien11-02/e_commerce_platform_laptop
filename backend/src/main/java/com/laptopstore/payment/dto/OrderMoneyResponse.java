package com.laptopstore.payment.dto;

import com.laptopstore.payment.port.OrderPaymentDetailView;

public record OrderMoneyResponse(
    Long totalDue,
    Long received,
    Long refundPending,
    Long refunded,
    Long collectOnDelivery
) {
    public static OrderMoneyResponse fromView(OrderPaymentDetailView.OrderMoneyView view) {
        if (view == null) {
            return null;
        }
        return new OrderMoneyResponse(
            view.totalDue(),
            view.received(),
            view.refundPending(),
            view.refunded(),
            view.collectOnDelivery()
        );
    }
}
