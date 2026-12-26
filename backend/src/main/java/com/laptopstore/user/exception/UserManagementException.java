package com.laptopstore.user.exception;

import org.springframework.http.HttpStatus;

public class UserManagementException extends RuntimeException {
    public enum Reason {
        USER_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản."),
        ADMIN_ACTION_FORBIDDEN(HttpStatus.FORBIDDEN, "Chỉ được thay đổi trạng thái tài khoản khách hàng."),
        USER_HAS_PENDING_ORDERS(HttpStatus.CONFLICT, "Khách hàng còn đơn đang xử lý."),
        USER_HAS_PENDING_REFUND(HttpStatus.CONFLICT, "Khách hàng còn khoản chờ hoàn."),
        ACCOUNT_CHECK_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Chưa thể kiểm tra đơn hàng và khoản chờ hoàn.");

        final HttpStatus status;
        final String message;

        Reason(HttpStatus status, String message) {
            this.status = status;
            this.message = message;
        }
    }

    final Reason reason;

    public UserManagementException(Reason reason) {
        this(reason, null);
    }

    public UserManagementException(Reason reason, Throwable cause) {
        super(reason.name(), cause);
        this.reason = reason;
    }
}
