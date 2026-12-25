package com.laptopstore.auth.repository;

import com.laptopstore.auth.entity.AuthSession;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface AuthSessionRepository extends Repository<AuthSession, UUID> {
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
