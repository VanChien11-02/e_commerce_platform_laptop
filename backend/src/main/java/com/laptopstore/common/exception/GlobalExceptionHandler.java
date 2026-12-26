package com.laptopstore.common.exception;

import com.fasterxml.jackson.core.JsonParseException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ElementKind;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.Errors;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import static com.laptopstore.common.exception.CommonErrorCode.*;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String INVALID_FIELD = "Giá trị không hợp lệ.";

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiError> application(AppException failure) {
        return ResponseEntity.status(failure.errorCode().status())
                .contentType(MediaType.APPLICATION_JSON).body(ApiError.from(failure));
    }

    // Spring MVC selects the status and headers (including Allow and Accept).
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception failure, Object body, HttpHeaders headers,
                                                              HttpStatusCode status, WebRequest request) {
        ApiError error = switch (status.value()) {
            case 400 -> badRequest(failure);
            case 500 -> {
                logFailure(failure);
                yield ApiError.of(INTERNAL_ERROR);
            }
            case 404 -> ApiError.of(RESOURCE_NOT_FOUND);
            case 405 -> ApiError.of(METHOD_NOT_ALLOWED);
            case 406 -> ApiError.of(NOT_ACCEPTABLE);
            case 415 -> ApiError.of(UNSUPPORTED_MEDIA_TYPE);
            default -> {
                if (status.is5xxServerError()) logFailure(failure);
                yield new ApiError(status.value(), "HTTP_" + status.value(),
                        status.is5xxServerError() ? INTERNAL_ERROR.message() : "Không thể xử lý yêu cầu.", Map.of());
            }
        };
        // Even a 406 must expose the JSON error contract when Accept excludes JSON.
        var responseHeaders = new HttpHeaders();
        responseHeaders.putAll(headers);
        responseHeaders.setContentType(MediaType.APPLICATION_JSON);
        return super.handleExceptionInternal(failure, error, responseHeaders, status, request);
    }

    private ApiError badRequest(Exception failure) {
        if (failure instanceof HttpMessageNotReadableException unreadable && unreadable.contains(JsonParseException.class)) {
            return ApiError.of(MALFORMED_JSON);
        }
        var fields = new LinkedHashMap<String, String>();
        switch (failure) {
            case MethodArgumentNotValidException invalid -> collectFields(invalid, fields);
            case HandlerMethodValidationException invalid -> invalid.getParameterValidationResults().forEach(result -> {
                if (result instanceof Errors errors) {
                    collectFields(errors, fields);
                } else {
                    fields.putIfAbsent(parameterName(result.getMethodParameter()), INVALID_FIELD);
                }
            });
            case MissingServletRequestParameterException missing -> fields.put(missing.getParameterName(), "Thiếu tham số.");
            case MethodArgumentTypeMismatchException mismatch -> fields.put(mismatch.getName(), INVALID_FIELD);
            default -> { /* Missing body or incompatible JSON value. */ }
        }
        return ApiError.of(VALIDATION_ERROR, fields);
    }

    private static void collectFields(Errors errors, Map<String, String> fields) {
        errors.getFieldErrors().forEach(field -> fields.putIfAbsent(field.getField(), INVALID_FIELD));
    }

    private static String parameterName(MethodParameter parameter) {
        var query = parameter.getParameterAnnotation(RequestParam.class);
        if (query != null && !query.name().isBlank()) return query.name();
        var path = parameter.getParameterAnnotation(PathVariable.class);
        if (path != null && !path.name().isBlank()) return path.name();
        return parameter.getParameterName() != null ? parameter.getParameterName() : "parameter";
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> constraint(ConstraintViolationException failure) {
        var fields = new LinkedHashMap<String, String>();
        for (var violation : failure.getConstraintViolations()) {
            // Only input constraints on controllers are public. Entity and return-value failures are internal.
            if (!violation.getRootBeanClass().isAnnotationPresent(RestController.class)) return internal(failure);
            String name = null;
            for (var node : violation.getPropertyPath()) {
                if (node.getKind() == ElementKind.RETURN_VALUE) return internal(failure);
                if (node.getKind() == ElementKind.PARAMETER || node.getKind() == ElementKind.PROPERTY) name = node.getName();
            }
            if (name != null) fields.putIfAbsent(name, INVALID_FIELD);
        }
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON)
                .body(ApiError.of(VALIDATION_ERROR, fields));
    }

    // Let the security filter chain keep the 401/403 distinction and authentication headers.
    @ExceptionHandler({AuthenticationException.class, AccessDeniedException.class})
    public void security(RuntimeException failure) {
        throw failure;
    }

    // A failed account lookup inside the authentication provider is an infrastructure failure.
    @ExceptionHandler({Exception.class, InternalAuthenticationServiceException.class})
    public ResponseEntity<ApiError> internal(Exception failure) {
        logFailure(failure);
        return ResponseEntity.internalServerError().contentType(MediaType.APPLICATION_JSON)
                .body(ApiError.of(INTERNAL_ERROR));
    }

    private static void logFailure(Exception failure) {
        // SQL and parser exception messages can contain request values.
        var cause = NestedExceptionUtils.getMostSpecificCause(failure);
        var location = Arrays.stream(failure.getStackTrace())
                .filter(frame -> frame.getClassName().startsWith("com.laptopstore.")).findFirst().orElse(null);
        LOG.error("Request failed: {} at {}", cause.getClass().getName(), location);
    }
}
