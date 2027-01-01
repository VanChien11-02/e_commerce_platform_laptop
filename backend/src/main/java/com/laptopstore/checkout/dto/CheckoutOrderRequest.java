package com.laptopstore.checkout.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.laptopstore.cart.dto.CartJsonNumbers;
import com.laptopstore.order.entity.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.UUID;
import com.laptopstore.order.port.DeliverySnapshot;

public record CheckoutOrderRequest(
    @NotNull UUID requestKey,
    @NotNull UUID quoteId,
    @NotNull DeliverySnapshot.Method deliveryMethod,
    @NotNull @Size(min = 1, max = 100)
    @JsonDeserialize(contentUsing = CartJsonNumbers.WholeLong.class) List<@NotNull @Positive Long> cartItemIds,
    @NotBlank @Size(max = 120) String recipientName,
    @NotBlank @Pattern(regexp = "\\+?[0-9][0-9 () .-]{7,17}[0-9]") String recipientPhone,
    @NotBlank @Size(max = 1000) String shippingAddress,
    @NotNull PaymentMethod paymentMethod,
    @Size(max = 64) String voucherCode,
    @NotNull @Valid ExpectedQuote expectedQuote
) {
    public CheckoutOrderRequest {
        recipientName = trim(recipientName); recipientPhone = trim(recipientPhone); shippingAddress = trim(shippingAddress);
        voucherCode = CheckoutPreviewRequest.normalizeCode(voucherCode);
    }
    private static String trim(String value) { return value == null ? null : value.trim(); }
    public record ExpectedQuote(
        @NotNull @Size(min = 1, max = 100) List<@NotNull @Valid ExpectedItem> items,
        @NotNull @PositiveOrZero @JsonDeserialize(using = CartJsonNumbers.WholeLong.class) Long discountAmount,
        @NotNull @Positive @JsonDeserialize(using = CartJsonNumbers.WholeLong.class) Long totalDue,
        @NotNull @PositiveOrZero @JsonDeserialize(using = CartJsonNumbers.WholeLong.class) Long shippingFee
    ) {}
    public record ExpectedItem(
        @NotNull @Positive @JsonDeserialize(using = CartJsonNumbers.WholeLong.class) Long cartItemId,
        @NotNull @Positive @JsonDeserialize(using = CartJsonNumbers.WholeLong.class) Long variantId,
        @NotNull @Positive @JsonDeserialize(using = CartJsonNumbers.WholeInteger.class) Integer quantity,
        @NotNull @Positive @JsonDeserialize(using = CartJsonNumbers.WholeLong.class) Long unitPrice
    ) {}
}
