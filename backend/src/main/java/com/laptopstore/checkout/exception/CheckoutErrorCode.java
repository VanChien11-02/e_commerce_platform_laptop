package com.laptopstore.checkout.exception;

import com.laptopstore.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum CheckoutErrorCode implements ErrorCode {
    CHECKOUT_INVALID_SELECTION(HttpStatus.BAD_REQUEST, "Danh sách dòng giỏ không hợp lệ hoặc trùng lặp."),
    CHECKOUT_QUOTE_CHANGED(HttpStatus.CONFLICT, "Giá, số lượng hoặc ưu đãi đã thay đổi. Vui lòng kiểm tra báo giá mới trước khi đặt hàng."),
    CHECKOUT_REQUEST_KEY_REUSED(HttpStatus.CONFLICT, "Lần đặt hàng này đã tạo một đơn với nội dung khác. Vui lòng xem lại đơn đã tạo."),
    CHECKOUT_PAYMENT_UNAVAILABLE(HttpStatus.CONFLICT, "Checkout hiện chỉ hỗ trợ thanh toán COD."),
    CHECKOUT_ATTEMPT_NOT_FOUND(HttpStatus.NOT_FOUND, "Chưa tìm thấy đơn của lần đặt hàng này.");
    private final HttpStatus status;
    private final String message;
    CheckoutErrorCode(HttpStatus status, String message) { this.status = status; this.message = message; }
    public HttpStatus status() { return status; }
    public String code() { return name(); }
    public String message() { return message; }
}
