package com.epam_final_project.domain;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "refresh_tokens")
@Data
@NoArgsConstructor
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 255)
    private String tokenHash;

    @Column(nullable = false, length = 255)
    private String username;

    @Column(nullable = false)
    private LocalDateTime expiry;

    @Column(nullable = false)
    private boolean revoked = false;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public RefreshToken(String tokenHash, String username, LocalDateTime expiry) {
        this.tokenHash = tokenHash;
        this.username = username;
        this.expiry = expiry;
        this.revoked = false;
        this.createdAt = LocalDateTime.now();
    }
}