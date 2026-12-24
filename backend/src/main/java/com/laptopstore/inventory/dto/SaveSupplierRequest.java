package com.laptopstore.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SaveSupplierRequest(
    @NotBlank(message = "Mã nhà cung cấp không được để trống.")
    @Size(max = 40, message = "Mã nhà cung cấp tối đa 40 ký tự.")
    String code,
    @NotBlank(message = "Tên nhà cung cấp không được để trống.")
    String name,
    @Size(max = 20, message = "Số điện thoại tối đa 20 ký tự.")
    String phone,
    String email,
    String address,
    @NotNull(message = "Trạng thái active là bắt buộc.")
    Boolean active
) {
}
