package com.laptopstore.voucher.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.NotNull;

public record SetVoucherActiveRequest(
    @NotNull @JsonDeserialize(using = VoucherJsonValues.BooleanValue.class) Boolean active
) {}
