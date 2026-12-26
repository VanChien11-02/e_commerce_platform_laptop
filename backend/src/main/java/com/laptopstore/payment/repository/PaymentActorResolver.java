package com.laptopstore.payment.repository;

import com.laptopstore.common.AppException;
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
public class PaymentActorResolver {
    private static final Pattern NUMERIC_ID = Pattern.compile("\\d+");

    private static final String FIND_BY_EMAIL_SQL =
        "SELECT id, email, role, active FROM users WHERE lower(btrim(email)) = ?";

    private static final String FIND_BY_ID_SQL =
        "SELECT id, email, role, active FROM users WHERE id = ?";

    private static final RowMapper<PaymentActor> ACTOR_ROW_MAPPER = (rs, rowNum) -> new PaymentActor(
        rs.getLong("id"),
        rs.getString("email"),
        rs.getString("role"),
        rs.getBoolean("active")
    );

    private final JdbcTemplate jdbcTemplate;

    public PaymentActorResolver(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public PaymentActor resolve(Authentication authentication) {
        if (authentication == null
            || authentication instanceof AnonymousAuthenticationToken
            || !authentication.isAuthenticated()
            || authentication.getName() == null) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Yêu cầu đăng nhập để tiếp tục.");
        }

        String principal = authentication.getName().trim();
        if (principal.isEmpty()) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Yêu cầu đăng nhập để tiếp tục.");
        }

        List<PaymentActor> matches = jdbcTemplate.query(
            FIND_BY_EMAIL_SQL,
            ACTOR_ROW_MAPPER,
            principal.toLowerCase(Locale.ROOT)
        );

        if (matches.isEmpty() && NUMERIC_ID.matcher(principal).matches()) {
            try {
                long userId = Long.parseLong(principal);
                matches = jdbcTemplate.query(FIND_BY_ID_SQL, ACTOR_ROW_MAPPER, userId);
            } catch (NumberFormatException ignored) {
                matches = List.of();
            }
        }

        if (matches.isEmpty()) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Không tìm thấy tài khoản người dùng.");
        }

        PaymentActor actor = matches.getFirst();
        if (!actor.active()) {
            throw new AppException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "Tài khoản đã bị vô hiệu hóa.");
        }

        return actor;
    }
}
