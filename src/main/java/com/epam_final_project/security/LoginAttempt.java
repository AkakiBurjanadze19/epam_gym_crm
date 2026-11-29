package com.epam_final_project.security;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "login_attempts")
@Data
@NoArgsConstructor
public class LoginAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @Column(nullable = false, unique = true)
    private String username;

    @Column(nullable = false)
    private int failedAttempts;

    private LocalDateTime lockedUntil;

    @Column(nullable = false)
    private LocalDateTime lastAttempt;

    public LoginAttempt(String username) {
        this.username = username;
        this.failedAttempts = 0;
        this.lastAttempt = LocalDateTime.now();
    }
}