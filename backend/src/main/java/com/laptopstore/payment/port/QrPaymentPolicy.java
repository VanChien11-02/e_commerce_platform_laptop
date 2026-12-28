package com.laptopstore.payment.port;

import java.time.Instant;

/**
 * Hợp đồng 2 pha cho luồng đặt đơn QR của TV2.
 *
 * <p>Thứ tự khóa toàn cục: {@code orders -> vouchers -> product_variants -> bank_transactions}.
 */
public interface QrPaymentPolicy {

    void assertWithinQrHours(Instant dbNow);

    /**
     * Gọi TRƯỚC khi TV2 khóa voucher hoặc {@code require_stock(...)}.
     * Cài đặt chạy trong giao dịch độc lập {@code REQUIRES_NEW / READ_COMMITTED} để giải phóng
     * mọi khóa {@code orders} và {@code product_variants} của đơn QR cũ trước khi quay lại TV2,
     * tránh deadlock AB-BA với thứ tự khóa toàn cục.
     */
    void prepareBeforeStockLock(Long userId);

    /**
     * Gọi SAU khi TV2 đã khóa voucher và {@code require_stock(...)} trong cùng giao dịch đặt đơn.
     */
    QrSessionTerms issueTermsAfterStockLock(String orderCode);
}
