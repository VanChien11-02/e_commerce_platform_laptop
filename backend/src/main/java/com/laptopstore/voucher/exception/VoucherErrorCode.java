package com.laptopstore.voucher.exception;

import com.laptopstore.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum VoucherErrorCode implements ErrorCode {
    VOUCHER_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy voucher."),
    VOUCHER_CODE_EXISTS(HttpStatus.CONFLICT, "Mã voucher đã tồn tại.");

    private final HttpStatus status;
    private final String message;
    VoucherErrorCode(HttpStatus status, String message) { this.status = status; this.message = message; }
    @Override public HttpStatus status() { return status; }
    @Override public String code() { return name(); }
    @Override public String message() { return message; }
}
