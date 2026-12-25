package com.laptopstore.auth.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "auth_refresh_history")
public class UsedRefreshToken {
    @Id
    @JsonIgnore
    @Column(name = "token_hash")
    private String tokenHash;

    @Column(name = "session_id", nullable = false)
    private UUID sessionId;

    protected UsedRefreshToken() {
    }

    public UsedRefreshToken(String tokenHash, UUID sessionId) {
        this.tokenHash = tokenHash;
        this.sessionId = sessionId;
    }
}
