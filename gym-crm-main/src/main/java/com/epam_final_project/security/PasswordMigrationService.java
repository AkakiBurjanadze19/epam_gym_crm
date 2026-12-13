package com.epam_final_project.security;

import com.epam_final_project.domain.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class PasswordMigrationService {

    private final PasswordEncoder passwordEncoder;

    public PasswordMigrationService(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Verifies a raw password against a stored password and migrates from plain text to BCrypt if needed.
     *
     * @param user the user entity containing the stored password
     * @param rawPassword the raw password to verify
     * @return true if password matches, false otherwise
     */
    public boolean verifyAndMigrate(User user, String rawPassword) {
        String storedPassword = user.getPassword();

        if (isBCryptEncoded(storedPassword)) {
            return passwordEncoder.matches(rawPassword, storedPassword);
        }

        // Legacy plain text - verify and migrate
        if (storedPassword != null && storedPassword.equals(rawPassword)) {
            user.setPassword(passwordEncoder.encode(rawPassword));
            return true;
        }

        return false;
    }

    /**
     * Verifies a raw password against a stored password without migration.
     * Used for backward compatibility checks.
     *
     * @param storedPassword the stored password (BCrypt or plain text)
     * @param rawPassword the raw password to verify
     * @return true if password matches, false otherwise
     */
    public boolean verifyPassword(String storedPassword, String rawPassword) {
        if (isBCryptEncoded(storedPassword)) {
            return passwordEncoder.matches(rawPassword, storedPassword);
        }
        return storedPassword != null && storedPassword.equals(rawPassword);
    }

    /**
     * Checks if a password is already BCrypt encoded.
     *
     * @param password the password to check
     * @return true if BCrypt encoded, false otherwise
     */
    public boolean isBCryptEncoded(String password) {
        return password != null && (password.startsWith("$2a$") || password.startsWith("$2b$") || password.startsWith("$2y$"));
    }
}