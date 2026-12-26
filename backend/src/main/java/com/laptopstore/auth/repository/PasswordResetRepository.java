package com.laptopstore.auth.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class PasswordResetRepository {
    private final JdbcTemplate db;

    public PasswordResetRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Request(UUID id, String otpHash, Instant otpExpires, int failures, String tokenHash,
                          Instant tokenExpires, Instant sent, int count, Instant window) {
        public boolean hasGrant(Instant now) {
            return tokenExpires != null && now.isBefore(tokenExpires);
        }
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    // Luôn khóa users trước. Khóa này bảo vệ cả trường hợp chưa có yêu cầu đầu tiên.
    public Request lock(long userId) {
        return db.query("""
                select * from password_reset_requests where user_id = ? for update
                """, (rs, row) -> new Request(rs.getObject("request_id", UUID.class), rs.getString("otp_hash"),
                instant(rs.getTimestamp("otp_expires_at")), rs.getInt("failed_attempts"),
                rs.getString("reset_token_hash"), instant(rs.getTimestamp("reset_expires_at")),
                instant(rs.getTimestamp("last_sent_at")), rs.getInt("send_count"),
                instant(rs.getTimestamp("window_started_at"))), userId).stream().findFirst().orElse(null);
    }

    public Long owner(String tokenHash) {
        return db.queryForList("select user_id from password_reset_requests where reset_token_hash = ?",
                Long.class, tokenHash).stream().findFirst().orElse(null);
    }

    public void issue(long userId, UUID id, String hash, Instant now, int count, Instant window) {
        db.update("""
                insert into password_reset_requests (user_id, request_id, otp_hash, otp_expires_at,
                    failed_attempts, last_sent_at, send_count, window_started_at)
                values (?, ?, ?, ?, 0, ?, ?, ?)
                on conflict (user_id) do update set
                    request_id = excluded.request_id, otp_hash = excluded.otp_hash,
                    otp_expires_at = excluded.otp_expires_at, failed_attempts = 0,
                    reset_token_hash = null, reset_expires_at = null, last_sent_at = excluded.last_sent_at,
                    send_count = excluded.send_count, window_started_at = excluded.window_started_at
                """, userId, id, hash, Timestamp.from(now.plusSeconds(300)), Timestamp.from(now), count, Timestamp.from(window));
    }

    public void failAttempt(long userId) {
        db.update("""
                update password_reset_requests set failed_attempts = failed_attempts + 1,
                    otp_hash = case when failed_attempts < 4 then otp_hash end,
                    otp_expires_at = case when failed_attempts < 4 then otp_expires_at end
                where user_id = ?
                """, userId);
    }

    public void grant(long userId, String hash, Instant expires) {
        db.update("""
                update password_reset_requests set otp_hash = null, otp_expires_at = null,
                    reset_token_hash = ?, reset_expires_at = ? where user_id = ?
                """, hash, Timestamp.from(expires), userId);
    }

    public void revoke(long userId) {
        db.update("""
                update password_reset_requests set otp_hash = null, otp_expires_at = null,
                    reset_token_hash = null, reset_expires_at = null where user_id = ?
                """, userId);
    }

    public boolean pending(long userId, UUID id, Instant now) {
        return Boolean.TRUE.equals(db.queryForObject("""
                select exists (select 1 from password_reset_requests
                    where user_id = ? and request_id = ? and otp_expires_at > ?)
                """, Boolean.class, userId, id, Timestamp.from(now)));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deliveryFailed(long userId, UUID id) {
        db.update("""
                update password_reset_requests set otp_hash = null, otp_expires_at = null
                where user_id = ? and request_id = ? and otp_hash is not null
                """, userId, id);
    }
}
