package com.laptopstore.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;

public record RecordBankTransactionRequest(
    @NotBlank String receivingAccount,
    @NotBlank String bankReference,
    @NotNull @Positive Long amount,
    @NotNull Instant creditedAt,
    @NotNull String content,
    String note
) {
}
