package com.epam_final_project.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** An access token (by {@code jti}) rejected before its natural expiry, e.g. the one used to log out. */
@Entity
@Table(name = "revoked_access_tokens")
public class RevokedAccessToken {

    @Id
    @Column(name = "token_id", length = 64)
    private String tokenId;

    @Column(name = "username", nullable = false)
    private String username;

    /** After this instant the token is expired anyway and the row can be purged. */
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected RevokedAccessToken() {
    }

    public RevokedAccessToken(String tokenId, String username, Instant expiresAt) {
        this.tokenId = tokenId;
        this.username = username;
        this.expiresAt = expiresAt;
    }

    public String getTokenId() {
        return tokenId;
    }

    public String getUsername() {
        return username;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
