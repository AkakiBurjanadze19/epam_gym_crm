package com.epam_final_project.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** All of the user's access tokens issued before {@code revokedBefore} are rejected (set on logout). */
@Entity
@Table(name = "access_token_cutoffs")
public class AccessTokenCutoff {

    @Id
    @Column(name = "username")
    private String username;

    @Column(name = "revoked_before", nullable = false)
    private Instant revokedBefore;

    protected AccessTokenCutoff() {
    }

    public AccessTokenCutoff(String username, Instant revokedBefore) {
        this.username = username;
        this.revokedBefore = revokedBefore;
    }

    public String getUsername() {
        return username;
    }

    public Instant getRevokedBefore() {
        return revokedBefore;
    }
}
