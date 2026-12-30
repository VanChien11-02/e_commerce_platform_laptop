package com.laptopstore.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record SaveVariantRequest(
    @NotBlank(message = "Mã SKU không được để trống.")
    @Size(max = 64, message = "Mã SKU tối đa 64 ký tự.")
    @Pattern(regexp = "^[A-Z0-9_-]+$", message = "Mã SKU chỉ gồm chữ in hoa, số, '_' hoặc '-'.")
    String sku,
    @NotNull(message = "CPU là bắt buộc.")
    Long cpuId,
    @NotNull(message = "RAM (GB) là bắt buộc.")
    @Positive(message = "RAM phải lớn hơn 0.")
    Integer ramGb,
    @NotNull(message = "SSD (GB) là bắt buộc.")
    @Positive(message = "SSD phải lớn hơn 0.")
    Integer ssdGb,
    @NotNull(message = "GPU là bắt buộc.")
    Long gpuId,
    @NotBlank(message = "Màu sắc không được để trống.")
    String color,
    @NotNull(message = "Giá niêm yết là bắt buộc.")
    @Positive(message = "Giá niêm yết phải lớn hơn 0.")
    Long listPrice,
    @Positive(message = "Giá khuyến mãi phải lớn hơn 0.")
    Long salePrice,
    @NotNull(message = "Số tháng bảo hành là bắt buộc.")
    @Positive(message = "Số tháng bảo hành phải lớn hơn 0.")
    Integer warrantyMonths,
    @NotNull(message = "Trạng thái active là bắt buộc.")
    Boolean active
) {
}
