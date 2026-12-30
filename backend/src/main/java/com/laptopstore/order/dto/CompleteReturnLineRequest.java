package com.laptopstore.order.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CompleteReturnLineRequest(
    @NotNull(message = "Thiếu variantId của dòng hoàn hàng.")
    Long variantId,

    @Min(value = 0, message = "Số máy đạt kiểm tra không được âm.")
    int goodQty,

    @Min(value = 0, message = "Số máy lỗi không được âm.")
    int damagedQty,

    @JsonAlias("reason")
    @Size(max = 500, message = "Ghi chú kiểm tra tối đa 500 ký tự.")
    String note
) {
}
