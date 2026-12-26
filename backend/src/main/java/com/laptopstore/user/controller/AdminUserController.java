package com.laptopstore.user.controller;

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
@RequestMapping("/api/v1/admin/users")
public record AdminUserController(UserManagementService users) {
    @GetMapping
    public UserPage list(@RequestParam MultiValueMap<String, String> params) {
        return users.list(AdminUserQuery.parse(params));
    }

    @GetMapping("/{id}")
    public AdminUser detail(@PathVariable String id) {
        return users.detail(userId(id));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable String id) {
        users.deactivate(userId(id));
    }

    @PostMapping("/{id}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restore(@PathVariable String id) {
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
