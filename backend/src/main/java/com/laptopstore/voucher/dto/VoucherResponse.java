package com.laptopstore.voucher.dto;

import java.time.Instant;

public record VoucherResponse(
    Long id, String code, DiscountType discountType, long discountValue, Long maxDiscount,
    long minOrderSubtotal, Integer usageLimit, Integer usageLimitPerUser,
    Instant startsAt, Instant endsAt, boolean active, long usageCount
) {}
