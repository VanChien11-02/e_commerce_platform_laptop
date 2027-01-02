package com.laptopstore.checkout.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.laptopstore.cart.dto.CartJsonNumbers;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Locale;
import com.laptopstore.order.port.DeliverySnapshot;

public record CheckoutPreviewRequest(
    @NotNull @Size(min = 1, max = 100)
    @JsonDeserialize(contentUsing = CartJsonNumbers.WholeLong.class) List<@NotNull @Positive Long> cartItemIds,
    @Size(max = 64) String voucherCode,
    @NotNull DeliverySnapshot.Method deliveryMethod,
    @Size(max=1000) String shippingAddress
) {
    public CheckoutPreviewRequest { voucherCode = normalizeCode(voucherCode); }
    public static String normalizeCode(String value) {
        return value == null || value.isBlank() ? null : value.trim().toUpperCase(Locale.ROOT);
    }
}
