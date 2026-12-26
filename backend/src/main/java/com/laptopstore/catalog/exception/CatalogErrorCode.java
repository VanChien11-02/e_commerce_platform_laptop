package com.laptopstore.catalog.exception;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.common.exception.ErrorCode;
import java.util.Map;
import org.springframework.http.HttpStatus;

public enum CatalogErrorCode implements ErrorCode {
    CATALOG_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy mẫu laptop hoặc phiên bản SKU."),
    PRODUCT_SLUG_EXISTS(HttpStatus.CONFLICT, "Slug sản phẩm đã tồn tại."),
    VARIANT_SKU_EXISTS(HttpStatus.CONFLICT, "Mã SKU đã tồn tại."),
    VARIANT_CONFIG_EXISTS(HttpStatus.CONFLICT, "Tổ hợp cấu hình đã tồn tại trong mẫu này."),
    VARIANT_LOCKED_BY_HISTORY(
        HttpStatus.CONFLICT,
        "Không thể thay đổi SKU hoặc cấu hình phần cứng của phiên bản đã có lịch sử kho hoặc đơn hàng."
    ),
    INVALID_CATEGORY(HttpStatus.BAD_REQUEST, "Một hoặc nhiều danh mục không tồn tại."),
    INVALID_IMAGE_POSITION(HttpStatus.BAD_REQUEST, "Vị trí ảnh bị trùng lặp."),
    INVALID_PRICE(HttpStatus.BAD_REQUEST, "Giá khuyến mãi phải lớn hơn 0 và nhỏ hơn giá niêm yết."),
    INVALID_BRAND(HttpStatus.BAD_REQUEST, "Hãng sản xuất không tồn tại."),
    INVALID_CPU(HttpStatus.BAD_REQUEST, "CPU không tồn tại."),
    INVALID_GPU(HttpStatus.BAD_REQUEST, "GPU không tồn tại."),
    DATA_CONFLICT(HttpStatus.CONFLICT, "Dữ liệu xung đột với ràng buộc hệ thống.");

    private final HttpStatus status;
    private final String message;

    CatalogErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public String message() {
        return message;
    }

    public AppException forField(String field) {
        return new AppException(this, Map.of(field, message));
    }
}
