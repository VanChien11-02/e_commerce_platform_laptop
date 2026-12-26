package com.laptopstore.order.port;

import com.laptopstore.order.entity.PaymentMethod;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Lệnh tạo đơn nội bộ để TV2 (checkout) gọi TV3 (order) trong cùng giao dịch đặt hàng.
 * Toàn bộ giá, cấu hình và thời hạn bảo hành đã được TV2 chốt lại theo dữ liệu máy chủ.
 */
public record CreateOrderCommand(
    Long userId,
    UUID requestKey,
    String orderCode,
    String recipient,
    String phone,
    String shippingAddress,
    PaymentMethod paymentMethod,
    Long voucherId,
    String voucherCode,
    long discount,
    long shippingFee,
    String transferCode,
    Instant createdAt,
    Instant payBy,
    Instant holdUntil,
    List<ItemSnapshot> items
) {
    public CreateOrderCommand {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record ItemSnapshot(
        Long variantId,
        String productName,
        String sku,
        String configuration,
        int warrantyMonths,
        long unitPrice,
        int quantity
    ) {
    }
}
