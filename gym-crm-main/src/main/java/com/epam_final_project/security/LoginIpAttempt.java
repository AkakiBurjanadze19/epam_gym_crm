package com.epam_final_project.security;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** All failed logins and password changes from one client IP, whatever the username (password spraying). */
@Entity
@Table(name = "login_ip_failures")
public class LoginIpAttempt extends FailedLoginCounter {

    @Id
    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    protected LoginIpAttempt() {
    }

    public LoginIpAttempt(String ipAddress, Instant now) {
        super(now);
        this.ipAddress = ipAddress;
    }

    public String getIpAddress() {
        return ipAddress;
    }
}
