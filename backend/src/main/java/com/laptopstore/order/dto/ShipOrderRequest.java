package com.laptopstore.order.dto;

import jakarta.validation.constraints.Size;

public record ShipOrderRequest(
    @Size(max = 100, message = "Mã vận chuyển tối đa 100 ký tự.")
    String trackingCode
) {
}
