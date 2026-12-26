package com.laptopstore.order.port;

/**
 * Cổng giao tiếp TV3 (order) -> TV4 (payment) để chuyển các giao dịch ngân hàng đã đối chiếu
 * của đơn sang chờ hoàn tiền khi hủy hoặc hoàn hàng.
 *
 * <p>Thứ tự khóa: TV3 luôn khóa {@code orders(orderId)} và {@code product_variants} tăng dần
 * trước khi gọi cổng này.
 */
public interface OrderRefundPort {

    int markOrderTransactionsPendingRefund(Long orderId, String reason);
}
