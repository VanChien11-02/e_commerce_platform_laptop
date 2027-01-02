package com.laptopstore.newsletter;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class NewsletterController {

    public record SubscribeRequest(
        @NotBlank(message = "Email là bắt buộc.")
        @Email(message = "Địa chỉ email không hợp lệ.")
        @Size(max = 255, message = "Email tối đa 255 ký tự.")
        String email
    ) {
        public SubscribeRequest {
            email = email == null ? null : email.trim();
        }
    }

    public record SubscriptionResponse(
        Long id,
        String email,
        Instant subscribedAt,
        boolean alreadySubscribed
    ) {}

    private final JdbcTemplate db;

    public NewsletterController(JdbcTemplate db) {
        this.db = db;
    }

    @PostMapping("/newsletter/subscriptions")
    @Operation(summary = "Đăng ký email nhận ưu đãi cuối tuần")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true)
    @Transactional
    public ResponseEntity<SubscriptionResponse> subscribe(@Valid @RequestBody SubscribeRequest request) {
        String normalized = request.email().trim().toLowerCase(Locale.ROOT);
        int inserted = db.update(
            "INSERT INTO newsletter_subscriptions (email) VALUES (?) ON CONFLICT (lower(btrim(email))) DO NOTHING",
            normalized
        );
        SubscriptionResponse row = db.queryForObject(
            "SELECT id, email, subscribed_at FROM newsletter_subscriptions WHERE lower(btrim(email)) = ?",
            (rs, rowNum) -> new SubscriptionResponse(
                rs.getLong("id"),
                rs.getString("email"),
                rs.getTimestamp("subscribed_at").toInstant(),
                inserted == 0
            ),
            normalized
        );
        HttpStatus status = inserted > 0 ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(row);
    }

    @GetMapping("/admin/newsletter/subscriptions")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "ADMIN · Danh sách email đăng ký nhận ưu đãi")
    public List<SubscriptionResponse> listSubscriptions() {
        return db.query(
            "SELECT id, email, subscribed_at FROM newsletter_subscriptions ORDER BY subscribed_at DESC, id DESC LIMIT 200",
            (rs, rowNum) -> new SubscriptionResponse(
                rs.getLong("id"),
                rs.getString("email"),
                rs.getTimestamp("subscribed_at").toInstant(),
                false
            )
        );
    }
}
