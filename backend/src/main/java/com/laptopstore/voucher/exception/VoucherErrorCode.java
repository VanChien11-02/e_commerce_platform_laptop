package com.laptopstore.voucher.exception;

import com.laptopstore.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum VoucherErrorCode implements ErrorCode {
    VOUCHER_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy voucher."),
    VOUCHER_CODE_EXISTS(HttpStatus.CONFLICT, "Mã voucher đã tồn tại."),
    VOUCHER_NOT_APPLICABLE(HttpStatus.CONFLICT, "Voucher không áp dụng cho giỏ hàng này hoặc đã hết hạn."),
    VOUCHER_LIMIT_REACHED(HttpStatus.CONFLICT, "Voucher đã hết lượt sử dụng cho bạn hoặc toàn cửa hàng.");

    private final HttpStatus status;
    private final String message;
    VoucherErrorCode(HttpStatus status, String message) { this.status = status; this.message = message; }
    @Override public HttpStatus status() { return status; }
    @Override public String code() { return name(); }
    @Override public String message() { return message; }
}
