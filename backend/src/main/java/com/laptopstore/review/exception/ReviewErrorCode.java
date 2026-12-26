package com.laptopstore.review.exception;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.common.exception.ErrorCode;
import java.util.Map;
import org.springframework.http.HttpStatus;

public enum ReviewErrorCode implements ErrorCode {
    REVIEW_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy đánh giá."),
    REVIEW_ACCESS_DENIED(HttpStatus.FORBIDDEN, "Chỉ chủ đơn hàng mới có quyền truy cập hoặc gửi đánh giá cho đơn này."),
    INVALID_REVIEW(HttpStatus.BAD_REQUEST, "Thông tin đánh giá không hợp lệ."),
    INVALID_RATING(HttpStatus.BAD_REQUEST, "Điểm đánh giá từ 1 đến 5 sao."),
    REVIEW_BODY_REQUIRED(HttpStatus.BAD_REQUEST, "Vui lòng nhập nội dung nhận xét."),
    ORDER_NOT_DELIVERED(HttpStatus.BAD_REQUEST, "Chỉ đơn hàng đã giao thành công mới được phép gửi đánh giá."),
    ORDER_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy dòng sản phẩm trong đơn hàng."),
    ALREADY_REVIEWED(HttpStatus.CONFLICT, "Mỗi dòng đơn hàng chỉ được đánh giá một lần.");

    private final HttpStatus status;
    private final String message;

    ReviewErrorCode(HttpStatus status, String message) {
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
