package com.laptopstore.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MarkReturningRequest(
    @NotBlank(message = "Bắt buộc nhập lý do giao hàng thất bại.")
    @Size(max = 500, message = "Lý do tối đa 500 ký tự.")
    String reason
) {
}
