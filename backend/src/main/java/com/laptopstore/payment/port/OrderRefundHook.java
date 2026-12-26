package com.laptopstore.payment.port;

public interface OrderRefundHook {

    int markOrderTransactionsPendingRefund(Long orderId, String reason);
}
