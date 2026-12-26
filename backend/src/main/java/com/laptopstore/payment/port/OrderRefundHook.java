package com.laptopstore.payment.port;

/**
 * Hook để TV3 chuyển các giao dịch đã đối soát sang chờ hoàn tiền khi hủy/trả đơn.
 *
 * <p>Thứ tự khóa toàn cục: TV3 PHẢI khóa {@code orders(orderId)} (và {@code product_variants}
 * tăng dần nếu cập nhật tồn kho) TRƯỚC khi gọi hook này, vì hook sẽ khóa
 * {@code bank_transactions} theo {@code id ASC FOR UPDATE}.
 */
public interface OrderRefundHook {

    int markOrderTransactionsPendingRefund(Long orderId, String reason);
}
