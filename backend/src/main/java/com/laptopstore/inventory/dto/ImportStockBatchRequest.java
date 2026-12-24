package com.laptopstore.inventory.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ImportStockBatchRequest(
    @NotNull(message = "Nhà cung cấp là bắt buộc.")
    Long supplierId,
    @NotBlank(message = "Mã lô nhập không được để trống.")
    @Size(max = 40, message = "Mã lô nhập tối đa 40 ký tự.")
    String referenceCode,
    @NotEmpty(message = "Cần ít nhất một dòng SKU để nhập kho.")
    List<@NotNull(message = "Dòng nhập không được null.") @Valid ImportBatchLineRequest> lines,
    String note
) {
}
