package com.epam_final_project.security;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/**
 * Failed logins (and wrong old passwords on a password change) for one username from one client IP.
 * Stored for unknown usernames too, so a lockout does not reveal whether the account exists.
 */
@Entity
@Table(name = "login_failures",
        uniqueConstraints = @UniqueConstraint(name = "uk_login_failures_username_ip", columnNames = {"username", "ip_address"}))
public class LoginAttempt extends FailedLoginCounter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "username", nullable = false)
    private String username;

    @Column(name = "ip_address", nullable = false, length = 64)
    private String ipAddress;

    protected LoginAttempt() {
    }

    public LoginAttempt(String username, String ipAddress, Instant now) {
        super(now);
        this.username = username;
        this.ipAddress = ipAddress;
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getIpAddress() {
        return ipAddress;
    }
}
