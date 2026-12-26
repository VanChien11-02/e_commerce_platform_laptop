package com.laptopstore.order.repository;

import com.laptopstore.common.AppException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component
public class OrderActorResolver {

    private static final Pattern NUMERIC_ID = Pattern.compile("\\d+");

    private static final String FIND_BY_EMAIL_SQL =
        "SELECT id, email, full_name, role, active FROM users WHERE lower(btrim(email)) = ?";

    private static final String FIND_BY_ID_SQL =
        "SELECT id, email, full_name, role, active FROM users WHERE id = ?";

    private static final RowMapper<OrderActor> ACTOR_ROW_MAPPER = (rs, rowNum) -> new OrderActor(
        rs.getLong("id"),
        rs.getString("email"),
        rs.getString("full_name"),
        rs.getString("role"),
        rs.getBoolean("active")
    );

    private final JdbcTemplate jdbcTemplate;

    public OrderActorResolver(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public OrderActor resolve(Authentication authentication) {
        if (authentication == null
            || authentication instanceof AnonymousAuthenticationToken
            || !authentication.isAuthenticated()) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Yêu cầu đăng nhập để tiếp tục.");
        }

        List<OrderActor> matches = List.of();
        Long principalUserId = extractPrincipalUserId(authentication.getPrincipal());
        if (principalUserId != null) {
            matches = jdbcTemplate.query(FIND_BY_ID_SQL, ACTOR_ROW_MAPPER, principalUserId);
        } else {
            String name = authentication.getName();
            String principal = name == null ? "" : name.trim();
            if (principal.isEmpty()) {
                throw new AppException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Yêu cầu đăng nhập để tiếp tục.");
            }
            matches = jdbcTemplate.query(
                FIND_BY_EMAIL_SQL,
                ACTOR_ROW_MAPPER,
                principal.toLowerCase(Locale.ROOT)
            );
            if (matches.isEmpty() && NUMERIC_ID.matcher(principal).matches()) {
                try {
                    long parsedId = Long.parseLong(principal);
                    matches = jdbcTemplate.query(FIND_BY_ID_SQL, ACTOR_ROW_MAPPER, parsedId);
                } catch (NumberFormatException ignored) {
                    matches = List.of();
                }
            }
        }

        if (matches.isEmpty()) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Không tìm thấy tài khoản người dùng.");
        }

        OrderActor actor = matches.getFirst();
        if (!actor.active()) {
            throw new AppException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "Tài khoản đã bị vô hiệu hóa.");
        }
        return actor;
    }

    public OrderActor requireAdmin(Authentication authentication) {
        OrderActor actor = resolve(authentication);
        if (!actor.isAdmin()) {
            throw new AppException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Chỉ quản trị viên mới có quyền thực hiện thao tác này.");
        }
        return actor;
    }

    private static Long extractPrincipalUserId(Object principal) {
        if (principal == null || principal instanceof String) {
            return null;
        }
        try {
            Method method = principal.getClass().getMethod("userId");
            Object result = method.invoke(principal);
            if (result instanceof Long id) {
                return id;
            }
            if (result instanceof Number num) {
                return num.longValue();
            }
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
        return null;
    }
}
