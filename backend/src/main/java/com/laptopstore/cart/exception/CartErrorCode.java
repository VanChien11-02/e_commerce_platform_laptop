package com.laptopstore.cart.exception;

import com.laptopstore.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum CartErrorCode implements ErrorCode {
    CART_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy dòng giỏ hàng."),
    CART_ACCOUNT_UNAVAILABLE(HttpStatus.CONFLICT, "Tài khoản hiện không thể cập nhật giỏ hàng."),
    CART_VARIANT_UNAVAILABLE(HttpStatus.CONFLICT, "Cấu hình này đã ngừng kinh doanh."),
    CART_STOCK_UNAVAILABLE(HttpStatus.CONFLICT, "Số lượng vượt quá tồn khả dụng hiện tại."),
    CART_TOTAL_TOO_LARGE(HttpStatus.CONFLICT, "Giá trị giỏ hàng vượt giới hạn hỗ trợ. Vui lòng giảm số lượng.");

    private final HttpStatus status;
    private final String message;
    CartErrorCode(HttpStatus status, String message) { this.status = status; this.message = message; }
    @Override public HttpStatus status() { return status; }
    @Override public String code() { return name(); }
    @Override public String message() { return message; }
}
