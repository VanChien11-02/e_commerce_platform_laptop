package com.laptopstore.auth.repository;

import com.laptopstore.auth.entity.UsedRefreshToken;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface UsedRefreshTokenRepository extends Repository<UsedRefreshToken, String> {
    UsedRefreshToken save(UsedRefreshToken token);

    boolean existsByTokenHashAndSessionId(String tokenHash, UUID sessionId);

    @Modifying
    @Query(value = """
            delete from auth_refresh_history h using auth_sessions s
            where h.session_id = s.id and s.expires_at <= :now
            """, nativeQuery = true)
    void deleteExpired(Instant now);
}
