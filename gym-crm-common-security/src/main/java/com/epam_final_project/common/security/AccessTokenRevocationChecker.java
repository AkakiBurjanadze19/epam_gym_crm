package com.epam_final_project.common.security;

import java.time.Instant;

/**
 * Optional hook for {@link JwtAuthenticationFilter}: lets an application reject access tokens that
 * are correctly signed and not yet expired, e.g. after logout. When no bean of this type exists,
 * tokens are trusted until they expire.
 */
@FunctionalInterface
public interface AccessTokenRevocationChecker {

    /**
     * @param tokenId  the token's {@code jti}, or {@code null} for tokens issued without one
     * @param username the token's subject
     * @param issuedAt the token's {@code iat} (second precision)
     * @return {@code true} if the token must not be accepted any more
     */
    boolean isRevoked(String tokenId, String username, Instant issuedAt);
}
