package com.laptopstore.checkout.dto;

import com.laptopstore.order.entity.PaymentMethod;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import com.laptopstore.order.port.DeliverySnapshot;

public record CheckoutQuote(
    List<Item> items, long subtotal, long discountAmount, long shippingFee, long totalDue,
    String voucherCode, Instant serverNow, List<PaymentMethod> availablePaymentMethods,
    UUID quoteId, Instant expiresAt, DeliverySnapshot delivery
) {
    public record Item(Long cartItemId, Long variantId, String sku, String productName, String configuration,
        int warrantyMonths, int quantity, long unitPrice, long lineTotal) {}
}
