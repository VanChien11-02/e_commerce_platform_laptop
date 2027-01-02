package com.laptopstore.ai.exception;

import com.laptopstore.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum AiErrorCode implements ErrorCode {
    AI_DISABLED(HttpStatus.SERVICE_UNAVAILABLE, "Trợ lý AI hiện đang tạm tắt. Vui lòng liên hệ nhân viên tư vấn qua Zalo."),
    AI_INVALID_REQUEST(HttpStatus.BAD_REQUEST, "Yêu cầu gửi tới trợ lý AI không hợp lệ."),
    AI_MESSAGE_TOO_LONG(HttpStatus.BAD_REQUEST, "Tin nhắn vượt quá độ dài tối đa cho phép."),
    AI_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Bạn đang gửi yêu cầu quá nhanh. Vui lòng đợi một lát rồi thử lại."),
    AI_PROVIDER_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "Trợ lý AI phản hồi quá thời gian quy định. Vui lòng thử lại."),
    AI_PROVIDER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Trợ lý AI đang tạm gián đoạn. Vui lòng thử lại sau hoặc liên hệ Zalo."),
    AI_CONVERSATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy phiên hội thoại."),
    AI_COMPARE_INSUFFICIENT_PRODUCTS(HttpStatus.BAD_REQUEST, "Cần ít nhất 2 mẫu laptop hợp lệ trong hệ thống để so sánh.");

    private final HttpStatus status;
    private final String message;

    AiErrorCode(HttpStatus status, String message) {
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
