package com.laptopstore.auth.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.laptopstore.auth.service.PasswordResetService;
import com.laptopstore.auth.service.RefreshCookieService;
import com.laptopstore.auth.service.ResetIpLimiter;
import com.laptopstore.common.exception.ApiError;
import com.laptopstore.common.exception.ValidationException;
import com.laptopstore.common.mail.MailSettings;
import com.laptopstore.user.dto.request.StrictStringDeserializer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.time.Clock;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.WebUtils;

@RestController
@RequestMapping("/api/v1/auth")
public class PasswordResetController {
    private static final String COOKIE = "PASSWORD_RESET_TOKEN";
    private static final String REQUEST = "X-Reset-Request";
    private final PasswordResetService service;
    private final ResetIpLimiter limiter;
    private final MailSettings settings;
    private final Validator validator;
    private final RefreshCookieService cookies;
    private final Clock clock;

    public PasswordResetController(PasswordResetService service, ResetIpLimiter limiter, MailSettings settings,
                                   Validator validator, RefreshCookieService cookies, Clock clock) {
        this.service = service;
        this.limiter = limiter;
        this.settings = settings;
        this.validator = validator;
        this.cookies = cookies;
        this.clock = clock;
    }

    public record ForgotPasswordRequest(@NotBlank @Email @Pattern(regexp = "[^\\x00]*")
                                        @JsonDeserialize(using = StrictStringDeserializer.class)
                                        String email) {
        public ForgotPasswordRequest {
            if (email != null) email = email.strip();
        }
    }

    public record ResetMessage(String message) {}

    public record VerifyOtpRequest(@JsonDeserialize(using = StrictStringDeserializer.class) String email,
                                   @JsonDeserialize(using = StrictStringDeserializer.class)
                                   @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String otp) {
        @Override
        public String toString() {
            return "VerifyOtpRequest[ẩn]";
        }
    }

    public record ResetPasswordRequest(@JsonDeserialize(using = StrictStringDeserializer.class)
                                       @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String newPassword) {
        @Override
        public String toString() {
            return "ResetPasswordRequest[ẩn]";
        }
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Yêu cầu gửi mã OTP qua email")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true, schema = @Schema(type = "string"))
    @ApiResponse(responseCode = "202", description = "Đã nhận yêu cầu",
            content = @Content(schema = @Schema(implementation = ResetMessage.class)))
    @ApiResponse(responseCode = "400", description = "Email không hợp lệ", content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "CSRF không hợp lệ", content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "429", description = "Quá nhiều yêu cầu", content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "503", description = "Chưa bật gửi thư", content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<?> forgot(@RequestBody ForgotPasswordRequest input, HttpServletRequest request) {
        if (!validator.validate(input).isEmpty()) throw new ValidationException(Map.of("email", "Email không hợp lệ."));
        if (!settings.enabled()) return unavailable();
        if (!limiter.allow(request.getRemoteAddr(), clock.instant())) {
            return error(429, "TOO_MANY_REQUESTS", "Quá nhiều yêu cầu. Vui lòng thử lại sau.");
        }
        service.request(input.email());
        return ResponseEntity.accepted().body(new ResetMessage(
                "Nếu email thuộc tài khoản đang hoạt động và đủ điều kiện, bạn sẽ nhận được mã OTP."));
    }

    @PostMapping("/verify-otp")
    @Operation(summary = "Xác minh OTP và cấp cookie đặt lại mật khẩu")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true, schema = @Schema(type = "string"))
    @ApiResponse(responseCode = "204", description = "Đã xác minh", content = @Content,
            headers = @Header(name = REQUEST, description = "Mã yêu cầu riêng của tab, gửi lại khi đặt mật khẩu",
                    schema = @Schema(type = "string", format = "uuid")))
    @ApiResponse(responseCode = "400", description = "Mã sai hoặc đã hết hạn", content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "CSRF không hợp lệ", content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "503", description = "Chưa bật gửi thư", content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<?> verify(@RequestBody VerifyOtpRequest input, HttpServletRequest request,
                                    HttpServletResponse response) {
        if (!settings.enabled()) return unavailable();
        var grant = service.verify(input.email(), input.otp()).orElse(null);
        if (grant == null) return error(400, "INVALID_OR_EXPIRED_OTP", "Mã OTP không đúng hoặc đã hết hạn.");
        cookie(response, request.isSecure(), grant.token(), 300);
        return ResponseEntity.noContent().header(REQUEST, grant.requestId().toString()).build();
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Đặt mật khẩu mới và kết thúc toàn bộ phiên đăng nhập của tài khoản")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true, schema = @Schema(type = "string"))
    @Parameter(name = REQUEST, in = ParameterIn.HEADER, required = true, schema = @Schema(type = "string", format = "uuid"))
    @Parameter(name = COOKIE, in = ParameterIn.COOKIE, required = true, schema = @Schema(type = "string"))
    @ApiResponse(responseCode = "204", description = "Đã đổi mật khẩu", content = @Content)
    @ApiResponse(responseCode = "400", description = "Mật khẩu hoặc yêu cầu không hợp lệ", content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "CSRF không hợp lệ", content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "503", description = "Chưa bật gửi thư", content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<?> reset(@RequestBody ResetPasswordRequest input, HttpServletRequest request,
                                   HttpServletResponse response) {
        if (!settings.enabled()) return unavailable();
        var token = WebUtils.getCookie(request, COOKIE);
        var result = service.reset(token == null ? null : token.getValue(), request.getHeader(REQUEST), input.newPassword());
        return switch (result) {
            case INVALID -> error(400, "INVALID_OR_EXPIRED_RESET_TOKEN", "Yêu cầu không hợp lệ hoặc đã hết hạn.");
            case SAME_PASSWORD -> error(400, "PASSWORD_SAME_AS_CURRENT", "Mật khẩu mới phải khác mật khẩu hiện tại.");
            case SUCCESS -> {
                cookie(response, request.isSecure(), "", 0);
                cookies.clearAndRotateCsrf(request, response);
                yield ResponseEntity.noContent().build();
            }
        };
    }

    private void cookie(HttpServletResponse response, boolean secure, String value, int age) {
        var cookie = new Cookie(COOKIE, value);
        cookie.setHttpOnly(true);
        cookie.setSecure(secure);
        cookie.setAttribute("SameSite", "Strict");
        cookie.setPath("/api/v1/auth/reset-password");
        cookie.setMaxAge(age);
        response.addCookie(cookie);
    }

    private ResponseEntity<ApiError> unavailable() {
        return error(503, "MAIL_SERVICE_UNAVAILABLE", "Dịch vụ gửi email hiện chưa sẵn sàng.");
    }

    private ResponseEntity<ApiError> error(int status, String code, String message) {
        return ResponseEntity.status(status).body(new ApiError(status, code, message, Map.of()));
    }
}
