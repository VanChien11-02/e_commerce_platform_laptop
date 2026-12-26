package com.laptopstore.common;

import jakarta.validation.ConstraintViolationException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.UncategorizedDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiError> handleAppException(AppException ex) {
        ApiError body = ApiError.of(ex.getStatus().value(), ex.getCode(), ex.getMessage());
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(
                error.getField(),
                error.getDefaultMessage() == null ? "Giá trị không hợp lệ." : error.getDefaultMessage()
            );
        }
        ApiError body = new ApiError(
            HttpStatus.BAD_REQUEST.value(),
            "VALIDATION_ERROR",
            "Dữ liệu đầu vào không hợp lệ.",
            fieldErrors
        );
        return ResponseEntity.badRequest().body(body);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiError> handleMethodValidation(HandlerMethodValidationException ex) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getParameterValidationResults().forEach(result -> {
            String name = result.getMethodParameter().getParameterName();
            if (name == null) {
                name = "parameter";
            }
            String message = result.getResolvableErrors().isEmpty()
                ? "Giá trị không hợp lệ."
                : String.valueOf(result.getResolvableErrors().get(0).getDefaultMessage());
            fieldErrors.putIfAbsent(name, message);
        });
        ApiError body = new ApiError(
            HttpStatus.BAD_REQUEST.value(),
            "VALIDATION_ERROR",
            "Tham số yêu cầu không hợp lệ.",
            fieldErrors
        );
        return ResponseEntity.badRequest().body(body);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableBody(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest()
            .body(ApiError.of(HttpStatus.BAD_REQUEST.value(), "MALFORMED_JSON", "Nội dung JSON không hợp lệ."));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> handleMissingParam(MissingServletRequestParameterException ex) {
        return ResponseEntity.badRequest()
            .body(ApiError.of(
                HttpStatus.BAD_REQUEST.value(),
                "MISSING_PARAMETER",
                "Thiếu tham số bắt buộc: " + ex.getParameterName() + "."
            ));
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, ConstraintViolationException.class})
    public ResponseEntity<ApiError> handleBadParameter(Exception ex) {
        return ResponseEntity.badRequest()
            .body(ApiError.of(HttpStatus.BAD_REQUEST.value(), "INVALID_PARAMETER", "Tham số yêu cầu không hợp lệ."));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleConflict(DataIntegrityViolationException ex) {
        if (containsToken(ex, "reviews_order_item_id_key")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.of(
                    HttpStatus.CONFLICT.value(),
                    "ALREADY_REVIEWED",
                    "Mỗi dòng đơn hàng chỉ được đánh giá một lần."
                ));
        }
        if (containsToken(ex, "one_pending_qr")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.of(
                    HttpStatus.CONFLICT.value(),
                    "PENDING_QR_EXISTS",
                    "Mỗi tài khoản chỉ được giữ tối đa một đơn QR đang chờ."
                ));
        }
        if (containsToken(ex, "order_status_history_order_id_status_key")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.of(
                    HttpStatus.CONFLICT.value(),
                    "INVALID_TRANSITION",
                    "Đơn hàng đã đi qua trạng thái này trước đó."
                ));
        }
        if (containsToken(ex, "stock_movements_order_id_variant_id_kind_key")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.of(
                    HttpStatus.CONFLICT.value(),
                    "STOCK_MOVEMENT_ALREADY_RECORDED",
                    "Biến động kho cho dòng đơn hàng này đã được ghi nhận trước đó."
                ));
        }
        if (containsToken(ex, "TRANSFER_LOCKED")) {
            return transferLockedResponse();
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ApiError.of(
                HttpStatus.CONFLICT.value(),
                "DATA_CONFLICT",
                "Dữ liệu xung đột với ràng buộc hệ thống."
            ));
    }

    @ExceptionHandler(UncategorizedDataAccessException.class)
    public ResponseEntity<ApiError> handleUncategorizedDataAccess(UncategorizedDataAccessException ex) {
        if (containsToken(ex, "STOCK_UNAVAILABLE")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.of(
                    HttpStatus.CONFLICT.value(),
                    "STOCK_UNAVAILABLE",
                    "Một hoặc nhiều SKU không đủ tồn khả dụng."
                ));
        }
        if (containsToken(ex, "INVALID_STOCK_REQUEST")) {
            return ResponseEntity.badRequest()
                .body(ApiError.of(
                    HttpStatus.BAD_REQUEST.value(),
                    "INVALID_STOCK_REQUEST",
                    "Yêu cầu kiểm tra tồn kho không hợp lệ."
                ));
        }
        if (containsToken(ex, "TRANSFER_LOCKED")) {
            return transferLockedResponse();
        }
        throw ex;
    }

    private static ResponseEntity<ApiError> transferLockedResponse() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ApiError.of(
                HttpStatus.CONFLICT.value(),
                "TRANSFER_LOCKED",
                "Giao dịch ngân hàng đã bị khóa, không thể thay đổi."
            ));
    }

    private static boolean containsToken(Throwable ex, String token) {
        Throwable current = ex;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && message.contains(token)) {
                return true;
            }
            Throwable cause = current.getCause();
            current = cause == current ? null : cause;
        }
        return false;
    }
}
