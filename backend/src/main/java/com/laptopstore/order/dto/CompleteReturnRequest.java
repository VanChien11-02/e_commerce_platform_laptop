package com.laptopstore.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record CompleteReturnRequest(
    @NotEmpty(message = "Cần ít nhất một dòng kiểm tra hàng hoàn.")
    List<@Valid CompleteReturnLineRequest> lines
) {
}
