package com.laptopstore.auth.repository;

import com.laptopstore.auth.entity.AuthSession;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface AuthSessionRepository extends Repository<AuthSession, UUID> {
    interface SessionKey {
        UUID getSid();
        Long getUserId();
    }

    // A single snapshot avoids a gap between the current hash and the history.
    // Do not put an unlocked AuthSession in the persistence context.
    @Query(value = """
            select id as sid, user_id as "userId" from auth_sessions where refresh_token_hash = :hash
            union all
            select s.id, s.user_id from auth_refresh_history h join auth_sessions s on s.id = h.session_id
            where h.token_hash = :hash
            """, nativeQuery = true)
    Optional<SessionKey> findByTokenHash(String hash);

    @Query("select s.userId from AuthSession s where s.id = :sid")
    Optional<Long> findOwner(UUID sid);

    @Modifying
    @Query("update AuthSession s set s.revokedAt = :now where s.userId = :userId and s.revokedAt is null")
    void revokeForUser(Long userId, java.time.Instant now);

    AuthSession save(AuthSession session);

    Optional<AuthSession> findById(UUID id);

    List<AuthSession> findByUserId(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from AuthSession s where s.id = :id")
    Optional<AuthSession> findByIdForUpdate(UUID id);

    @Query(value = """
            select u.role from auth_sessions s join users u on u.id = s.user_id
            where s.id = :sid and s.user_id = :userId and s.revoked_at is null
                and s.expires_at > :now and u.deleted_at is null
            """, nativeQuery = true)
    Optional<String> findActiveRole(UUID sid, Long userId, java.time.Instant now);
}
