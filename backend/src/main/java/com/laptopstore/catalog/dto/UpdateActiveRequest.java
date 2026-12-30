package com.laptopstore.catalog.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateActiveRequest(
    @NotNull(message = "Trạng thái active là bắt buộc.")
    Boolean active
) {
}
