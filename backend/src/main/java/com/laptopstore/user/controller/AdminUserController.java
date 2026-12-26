package com.laptopstore.user.controller;

import com.laptopstore.common.exception.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import com.laptopstore.common.exception.ValidationException;
import com.laptopstore.user.dto.request.AdminUserQuery;
import com.laptopstore.user.dto.response.AdminUser;
import com.laptopstore.user.dto.response.UserPage;
import com.laptopstore.user.service.UserManagementService;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc phiên không hợp lệ",
        content = @Content(schema = @Schema(implementation = ApiError.class)))
@ApiResponse(responseCode = "403", description = "Thiếu quyền hoặc CSRF không hợp lệ",
        content = @Content(schema = @Schema(implementation = ApiError.class)))
@RequestMapping("/api/v1/admin/users")
public record AdminUserController(UserManagementService users) {
    @GetMapping
    @Operation(summary = "ADMIN · Lọc tài khoản")
    @Parameter(name = "q", in = ParameterIn.QUERY, description = "Tên hoặc email", schema = @Schema(type = "string"))
    @Parameter(name = "status", in = ParameterIn.QUERY,
            schema = @Schema(allowableValues = {"ACTIVE", "DELETED", "ALL"}, defaultValue = "ACTIVE"))
    @Parameter(name = "page", in = ParameterIn.QUERY, schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
    @Parameter(name = "size", in = ParameterIn.QUERY,
            schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
    @Parameter(name = "sort", in = ParameterIn.QUERY, description = "createdAt, email, fullName hoặc id kèm ,asc hoặc ,desc",
            schema = @Schema(type = "string", defaultValue = "createdAt,desc"))
    @ApiResponse(responseCode = "200", description = "Thành công", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public UserPage list(@Parameter(hidden = true) @RequestParam MultiValueMap<String, String> params) {
        return users.list(AdminUserQuery.parse(params));
    }

    @GetMapping("/{id}")
    @Operation(summary = "ADMIN · Xem tài khoản")
    @ApiResponse(responseCode = "200", description = "Thành công", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy tài khoản",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public AdminUser detail(@Parameter(schema = @Schema(implementation = Long.class, minimum = "1"))
            @PathVariable String id) {
        return users.detail(userId(id));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "ADMIN · Ngừng tài khoản CUSTOMER")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true,
            description = "Giá trị cookie XSRF-TOKEN hiện tại", schema = @Schema(type = "string"))
    @ApiResponse(responseCode = "204", description = "Thành công", content = @Content)
    @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy tài khoản",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "Còn đơn hàng hoặc khoản hoàn tiền đang xử lý",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "503", description = "Chưa thể xác minh đơn hàng và hoàn tiền",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@Parameter(schema = @Schema(implementation = Long.class, minimum = "1"))
            @PathVariable String id) {
        users.deactivate(userId(id));
    }

    @PostMapping("/{id}/restore")
    @Operation(summary = "ADMIN · Khôi phục tài khoản CUSTOMER")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true,
            description = "Giá trị cookie XSRF-TOKEN hiện tại", schema = @Schema(type = "string"))
    @ApiResponse(responseCode = "204", description = "Thành công", content = @Content)
    @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy tài khoản",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restore(@Parameter(schema = @Schema(implementation = Long.class, minimum = "1"))
            @PathVariable String id) {
        users.restore(userId(id));
    }

    private static Long userId(String value) {
        if (value.matches("[1-9][0-9]{0,18}")) {
            try {
                return Long.valueOf(value);
            } catch (NumberFormatException ignored) {
                // An overflowing ID has the same response as a malformed ID.
            }
        }
        throw new ValidationException(Map.of("id", "ID tài khoản không hợp lệ."));
    }
}
