package com.laptopstore.payment.dto;

import java.util.List;

public record ExpireOverdueResponse(
    int expiredCount,
    List<Long> expiredOrderIds
) {
    public ExpireOverdueResponse {
        expiredOrderIds = expiredOrderIds == null ? List.of() : List.copyOf(expiredOrderIds);
    }
}
