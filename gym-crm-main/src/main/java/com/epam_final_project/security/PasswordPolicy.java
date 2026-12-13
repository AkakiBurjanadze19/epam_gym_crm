package com.epam_final_project.security;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Rules for a password chosen by the user (password change).
 * <ul>
 *   <li>at least {@value #MIN_LENGTH} characters;</li>
 *   <li>at most {@value #MAX_BYTES} bytes in UTF-8: BCrypt only uses the first 72 bytes, so anything
 *       beyond them would silently not count (and longer inputs are what CVE-2025-22228 is about);</li>
 *   <li>different from the old password.</li>
 * </ul>
 * Generated registration passwords (10 lowercase letters) satisfy it.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_BYTES = 72;

    static final String TOO_SHORT = "New password must be at least " + MIN_LENGTH + " characters";
    static final String TOO_LONG = "New password must be at most " + MAX_BYTES + " bytes (UTF-8)";
    static final String UNCHANGED = "New password must differ from the old password";

    private PasswordPolicy() {
    }

    /**
     * @param oldPassword the current password as sent by the client; may be null
     * @return the message of the first rule {@code newPassword} breaks, or empty if it is acceptable
     */
    public static Optional<String> violation(String newPassword, String oldPassword) {
        if (newPassword == null || newPassword.codePointCount(0, newPassword.length()) < MIN_LENGTH) {
            return Optional.of(TOO_SHORT);
        }
        if (newPassword.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return Optional.of(TOO_LONG);
        }
        if (newPassword.equals(oldPassword)) {
            return Optional.of(UNCHANGED);
        }
        return Optional.empty();
    }
}
