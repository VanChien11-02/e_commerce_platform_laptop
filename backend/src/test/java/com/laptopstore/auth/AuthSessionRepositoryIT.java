package com.laptopstore.auth;

import com.laptopstore.IntegrationDatabase;
import com.laptopstore.auth.entity.AuthSession;
import com.laptopstore.auth.repository.AuthSessionRepository;
import com.laptopstore.user.entity.User;
import com.laptopstore.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("it")
class AuthSessionRepositoryIT extends IntegrationDatabase {
    @Autowired AuthSessionRepository sessions;
    @Autowired UserRepository users;
    @Autowired EntityManager entityManager;
    @Autowired JdbcTemplate db;

    private final Instant created = Instant.parse("2026-12-25T00:00:00Z");
    private final Instant expires = Instant.parse("2027-01-01T00:00:00Z");
    private Long userId;

    @BeforeEach
    void createUser() {
        userId = users.save(new User("user@example.org", "fixture", "User", created)).getId();
    }

    @Test
    void findsSessionByUuidAndOwner() {
        var session = sessions.save(new AuthSession(userId, "fixture-hash", created));
        entityManager.flush();
        UUID id = session.getId();
        entityManager.clear();

        var stored = sessions.findById(id).orElseThrow();
        assertThat(stored.getUserId()).isEqualTo(userId);
        assertThat(stored.getRefreshTokenHash()).isEqualTo("fixture-hash");
        assertThat(stored.getCreatedAt()).isEqualTo(created);
        assertThat(stored.getExpiresAt()).isEqualTo(expires);
        assertThat(stored.getRevokedAt()).isNull();
        assertThat(sessions.findByUserId(userId)).containsExactly(stored);
        assertThat(sessions.findByUserId(-1L)).isEmpty();
        assertThat(sessions.findByIdForUpdate(id)).contains(stored);
    }

    @Test
    void rejectsUnknownOwner() {
        assertRejected(-1L, expires, null, "23503");
    }

    @Test
    void rejectsDuplicateHash() {
        insert(userId, expires, null);
        assertRejected(userId, expires, null, "23505");
    }

    @Test
    void rejectsExpirationAtCreation() {
        assertRejected(userId, created, null, "23514");
    }

    @Test
    void rejectsRevocationBeforeCreation() {
        assertRejected(userId, expires, created.minusSeconds(1), "23514");
    }

    private void assertRejected(Long owner, Instant expiry, Instant revoked, String sqlState) {
        assertThatThrownBy(() -> insert(owner, expiry, revoked))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().isInstanceOfSatisfying(SQLException.class,
                        error -> assertThat(error.getSQLState()).isEqualTo(sqlState));
    }

    private void insert(Long owner, Instant expiry, Instant revoked) {
        db.update("""
            insert into auth_sessions (id, user_id, refresh_token_hash, created_at, expires_at, revoked_at)
            values (?, ?, 'fixture-hash', ?, ?, ?)
            """, UUID.randomUUID(), owner, Timestamp.from(created), Timestamp.from(expiry),
                revoked == null ? null : Timestamp.from(revoked));
    }
}
