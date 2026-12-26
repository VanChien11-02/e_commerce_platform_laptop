package com.laptopstore.auth.controller;

import com.laptopstore.auth.dto.request.LoginRequest;
import com.laptopstore.auth.dto.request.RegisterRequest;
import com.laptopstore.auth.dto.response.AuthResponse;
import com.laptopstore.auth.exception.AuthErrorCode;
import com.laptopstore.auth.service.AuthService;
import com.laptopstore.auth.service.RefreshCookieService;
import com.laptopstore.auth.service.SessionService;
import com.laptopstore.auth.service.SessionService.IssuedSession;
import com.laptopstore.common.exception.ApiError;
import com.laptopstore.common.exception.AppException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService auth;
    private final SessionService sessions;
    private final RefreshCookieService cookies;

    public AuthController(AuthService auth, SessionService sessions, RefreshCookieService cookies) {
        this.auth = auth;
        this.sessions = sessions;
        this.cookies = cookies;
    }

    @PostMapping("/register")
    @Operation(summary = "Đăng ký CUSTOMER và tạo phiên")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true,
            description = "Giá trị cookie XSRF-TOKEN hiện tại", schema = @Schema(type = "string"))
    @ApiResponse(responseCode = "201", description = "Thành công", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Thiếu quyền hoặc CSRF không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "Email đã tồn tại",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@RequestBody RegisterRequest body, HttpServletRequest request, HttpServletResponse response) {
        return signedIn(auth.register(body), request, response);
    }

    @PostMapping("/login")
    @Operation(summary = "Đăng nhập và tạo phiên")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true,
            description = "Giá trị cookie XSRF-TOKEN hiện tại", schema = @Schema(type = "string"))
    @ApiResponse(responseCode = "200", description = "Thành công", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc phiên không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Thiếu quyền hoặc CSRF không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public AuthResponse login(@RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        return signedIn(auth.login(body), request, response);
    }

    private AuthResponse signedIn(IssuedSession issued, HttpServletRequest request, HttpServletResponse response) {
        cookies.write(issued, request, response);
        cookies.rotateCsrf(request, response);
        return issued.response();
    }

    @PostMapping("/refresh")
    @Operation(summary = "Đổi cookie refresh lấy phiên mới")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true,
            description = "Giá trị cookie XSRF-TOKEN hiện tại", schema = @Schema(type = "string"))
    @Parameter(name = "REFRESH_TOKEN", in = ParameterIn.COOKIE, required = true, schema = @Schema(type = "string"))
    @ApiResponse(responseCode = "200", description = "Thành công",
            content = @Content(schema = @Schema(implementation = AuthResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc phiên không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Thiếu quyền hoặc CSRF không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public AuthResponse refresh(HttpServletRequest request, HttpServletResponse response) {
        var issued = sessions.refresh(cookies.read(request))
                .orElseThrow(() -> new AppException(AuthErrorCode.INVALID_REFRESH_TOKEN));
        cookies.write(issued, request, response);
        return issued.response();
    }

    @PostMapping("/logout")
    @Operation(summary = "Đăng xuất phiên của cookie hiện tại")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true,
            description = "Giá trị cookie XSRF-TOKEN hiện tại", schema = @Schema(type = "string"))
    @Parameter(name = "REFRESH_TOKEN", in = ParameterIn.COOKIE, required = false, schema = @Schema(type = "string"))
    @ApiResponse(responseCode = "204", description = "Thành công", content = @Content)
    @ApiResponse(responseCode = "403", description = "Thiếu quyền hoặc CSRF không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        sessions.logout(cookies.read(request));
        cookies.clearAndRotateCsrf(request, response);
    }

    @ExceptionHandler({BadCredentialsException.class, DisabledException.class})
    public ResponseEntity<ApiError> invalidCredentials() {
        var code = AuthErrorCode.INVALID_CREDENTIALS;
        return ResponseEntity.status(code.status()).contentType(MediaType.APPLICATION_JSON).body(ApiError.of(code));
    }
}
