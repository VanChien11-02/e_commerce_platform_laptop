package com.laptopstore.payment.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record VerifyQrOrderRequest(
    @NotEmpty List<@NotNull Long> transactionIds
) {
}
