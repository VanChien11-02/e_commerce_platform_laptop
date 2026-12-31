package com.laptopstore.voucher.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

public record SaveVoucherRequest(
    @NotBlank @Size(max = 40) @Pattern(regexp = "[A-Z0-9_-]+") String code,
    @NotNull DiscountType discountType,
    @NotNull @Positive @Max(9007199254740991L) @JsonDeserialize(using = VoucherJsonValues.WholeLong.class) Long discountValue,
    @Positive @Max(9007199254740991L) @JsonDeserialize(using = VoucherJsonValues.WholeLong.class) Long maxDiscount,
    @NotNull @PositiveOrZero @Max(9007199254740991L) @JsonDeserialize(using = VoucherJsonValues.WholeLong.class) Long minOrderSubtotal,
    @Positive @JsonDeserialize(using = VoucherJsonValues.WholeInteger.class) Integer usageLimit,
    @Positive @JsonDeserialize(using = VoucherJsonValues.WholeInteger.class) Integer usageLimitPerUser,
    @NotNull Instant startsAt,
    @NotNull Instant endsAt,
    @NotNull @JsonDeserialize(using = VoucherJsonValues.BooleanValue.class) Boolean active
) {
    public SaveVoucherRequest {
        code = code == null ? null : code.trim().toUpperCase(Locale.ROOT);
        startsAt = startsAt == null ? null : startsAt.truncatedTo(ChronoUnit.MICROS);
        endsAt = endsAt == null ? null : endsAt.truncatedTo(ChronoUnit.MICROS);
    }
}
