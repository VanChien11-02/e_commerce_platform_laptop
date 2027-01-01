package com.laptopstore.checkout.exception;

import com.laptopstore.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum CheckoutErrorCode implements ErrorCode {
    CHECKOUT_INVALID_SELECTION(HttpStatus.BAD_REQUEST, "Danh sách dòng giỏ không hợp lệ hoặc trùng lặp."),
    CHECKOUT_QUOTE_CHANGED(HttpStatus.CONFLICT, "Giá, số lượng hoặc ưu đãi đã thay đổi. Vui lòng kiểm tra báo giá mới trước khi đặt hàng."),
    CHECKOUT_REQUEST_KEY_REUSED(HttpStatus.CONFLICT, "Lần đặt hàng này đã tạo một đơn với nội dung khác. Vui lòng xem lại đơn đã tạo."),
    CHECKOUT_PAYMENT_UNAVAILABLE(HttpStatus.CONFLICT, "Checkout hiện chỉ hỗ trợ thanh toán COD."),
    CHECKOUT_ATTEMPT_NOT_FOUND(HttpStatus.NOT_FOUND, "Chưa tìm thấy đơn của lần đặt hàng này."),
    CHECKOUT_QUOTE_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy báo giá của bạn."),
    CHECKOUT_QUOTE_EXPIRED(HttpStatus.CONFLICT, "Báo giá đã hết hạn. Vui lòng lấy và kiểm tra báo giá mới."),
    CHECKOUT_QUOTE_USED(HttpStatus.CONFLICT, "Báo giá đã được sử dụng. Vui lòng kiểm tra đơn đã tạo."),
    DELIVERY_NOT_CONFIGURED(HttpStatus.CONFLICT, "Chưa cấu hình dịch vụ tính quãng đường giao hàng."),
    DELIVERY_UNAVAILABLE(HttpStatus.CONFLICT, "Chưa thể giao theo phương thức hoặc địa chỉ này."),
    DELIVERY_POLICY_CHANGED(HttpStatus.CONFLICT, "Chính sách giao hàng đã thay đổi. Vui lòng lấy báo giá mới.");
    private final HttpStatus status;
    private final String message;
    CheckoutErrorCode(HttpStatus status, String message) { this.status = status; this.message = message; }
    public HttpStatus status() { return status; }
    public String code() { return name(); }
    public String message() { return message; }
}
