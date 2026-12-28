package com.laptopstore.user.controller;

import com.laptopstore.common.exception.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import com.laptopstore.common.identity.CurrentUserProvider;
import com.laptopstore.common.web.SignOutCookies;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.dto.request.ChangePasswordRequest;
import com.laptopstore.user.dto.request.UpdateProfileRequest;
import com.laptopstore.user.dto.response.UserProfile;
import com.laptopstore.user.service.UserProfileService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc phiên không hợp lệ",
        content = @Content(schema = @Schema(implementation = ApiError.class)))
@ApiResponse(responseCode = "403", description = "Thiếu quyền hoặc CSRF không hợp lệ",
        content = @Content(schema = @Schema(implementation = ApiError.class)))
@RequestMapping("/api/v1/users/me")
public class UserController {
    private final CurrentUserProvider current;
    private final UserAccountApi accounts;
    private final UserProfileService profiles;
    private final SignOutCookies cookies;

    public UserController(CurrentUserProvider current, UserAccountApi accounts,
                          UserProfileService profiles, SignOutCookies cookies) {
        this.current = current;
        this.accounts = accounts;
        this.profiles = profiles;
        this.cookies = cookies;
    }

    @GetMapping
    @Operation(summary = "CUSTOMER hoặc ADMIN · Xem hồ sơ")
    @ApiResponse(responseCode = "200", description = "Thành công", useReturnTypeSchema = true)
    public UserProfile me() {
        return accounts.activeProfile(current.require().userId())
                .orElseThrow(() -> new CredentialsExpiredException("Inactive account"));
    }

    @PutMapping
    @Operation(summary = "CUSTOMER hoặc ADMIN · Cập nhật hồ sơ")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true,
            description = "Giá trị cookie XSRF-TOKEN hiện tại", schema = @Schema(type = "string"))
    @ApiResponse(responseCode = "200", description = "Thành công", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public UserProfile update(@RequestBody UpdateProfileRequest body) {
        return profiles.update(current.require(), body);
    }

    @PutMapping("/password")
    @Operation(summary = "CUSTOMER hoặc ADMIN · Đổi mật khẩu và thu hồi mọi phiên")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true,
            description = "Giá trị cookie XSRF-TOKEN hiện tại", schema = @Schema(type = "string"))
    @ApiResponse(responseCode = "204", description = "Thành công", content = @Content)
    @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@RequestBody ChangePasswordRequest body,
                               HttpServletRequest request, HttpServletResponse response) {
        profiles.changePassword(current.require(), body);
        cookies.clearAndRotateCsrf(request, response);
    }
}
