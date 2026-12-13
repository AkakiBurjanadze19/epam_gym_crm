package com.epam_final_project.service;

public interface PasswordChangeService {
    /**
     * Changes the user's password after checking the old one, then revokes all of the user's refresh
     * tokens and every access token issued up to the end of the next second (all sessions, including
     * the caller's, and any login still in flight): the client must log in again with the new password.
     * <p>
     * A wrong {@code oldPassword} counts as a failed login for (username, {@code clientIp}) and is
     * subject to the same lockout. The new password must satisfy
     * {@link com.epam_final_project.security.PasswordPolicy} (checked on the request DTO).
     */
    void changeLogin(String username, String oldPassword, String newPassword, String clientIp);
}
