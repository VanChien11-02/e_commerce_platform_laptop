package com.laptopstore.auth.exception;

import com.laptopstore.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum AuthErrorCode implements ErrorCode {
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không đúng."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập không hợp lệ."),
    INVALID_OR_EXPIRED_OTP(HttpStatus.BAD_REQUEST, "Mã OTP không đúng hoặc đã hết hạn."),
    INVALID_OR_EXPIRED_RESET_TOKEN(HttpStatus.BAD_REQUEST, "Yêu cầu không hợp lệ hoặc đã hết hạn."),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "Quá nhiều yêu cầu. Vui lòng thử lại sau."),
    MAIL_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ gửi email hiện chưa sẵn sàng.");

    private final HttpStatus status;
    private final String message;

    AuthErrorCode(HttpStatus status, String message) {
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
}
