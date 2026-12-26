package com.laptopstore.user.exception;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.common.exception.ErrorCode;
import java.util.Map;
import org.springframework.http.HttpStatus;

public enum UserErrorCode implements ErrorCode {
    EMAIL_EXISTS(HttpStatus.CONFLICT, "Email đã được sử dụng."),
    WRONG_PASSWORD(HttpStatus.BAD_REQUEST, "Mật khẩu hiện tại không đúng."),
    PASSWORD_SAME_AS_CURRENT(HttpStatus.BAD_REQUEST, "Mật khẩu mới phải khác mật khẩu hiện tại."),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản."),
    ADMIN_ACTION_FORBIDDEN(HttpStatus.FORBIDDEN, "Chỉ được thay đổi trạng thái tài khoản khách hàng."),
    USER_HAS_PENDING_ORDERS(HttpStatus.CONFLICT, "Khách hàng còn đơn đang xử lý."),
    USER_HAS_PENDING_REFUND(HttpStatus.CONFLICT, "Khách hàng còn khoản chờ hoàn."),
    ACCOUNT_CHECK_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Chưa thể kiểm tra đơn hàng và khoản chờ hoàn.");

    private final HttpStatus status;
    private final String message;

    UserErrorCode(HttpStatus status, String message) {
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

    public static AppException samePassword() {
        return PASSWORD_SAME_AS_CURRENT.forField("newPassword");
    }
}
