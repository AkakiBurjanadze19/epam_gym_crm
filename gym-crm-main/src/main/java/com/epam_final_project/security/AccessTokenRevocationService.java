package com.epam_final_project.security;

import com.epam_final_project.common.security.AccessTokenRevocationChecker;
import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.domain.AccessTokenCutoff;
import com.epam_final_project.domain.RevokedAccessToken;
import com.epam_final_project.repository.AccessTokenCutoffRepository;
import com.epam_final_project.repository.RevokedAccessTokenRepository;
import io.jsonwebtoken.JwtException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Makes logout effective for access tokens, which are otherwise valid until they expire (24 h).
 * <p>
 * Logout records two things:
 * <ul>
 *   <li>a <b>cutoff</b> for the user: every access token issued before the logout second is rejected
 *       (all sessions; the comparison is strict because {@code iat} has second precision, so a new
 *       login in the same second is not rejected by mistake);</li>
 *   <li>the <b>jti</b> of the token used to log out, which covers a token issued in that same second.</li>
 * </ul>
 * Deleting an account ({@link #revokeAllIncludingCurrentSecond}) and changing the password
 * ({@link #revokeAllForPasswordChange}) use an <b>inclusive</b> cutoff instead. Usernames are reused
 * ({@code First.Last}), so no token of a deleted account may survive; and after a password change no
 * token obtained with the old password may survive, including one minted by a login that was still in
 * flight. The price is that tokens issued until the cutoff are dead on arrival, so login refuses to
 * issue them ({@link #secondsUntilNewTokensAccepted}).
 * <p>
 * A cutoff only ever moves forward. Rows are purged once the tokens they refer to have expired anyway.
 */
@Service
public class AccessTokenRevocationService implements AccessTokenRevocationChecker {

    private static final Logger log = LoggerFactory.getLogger(AccessTokenRevocationService.class);

    private final RevokedAccessTokenRepository revokedTokenRepository;
    private final AccessTokenCutoffRepository cutoffRepository;
    private final JwtService jwtService;

    public AccessTokenRevocationService(RevokedAccessTokenRepository revokedTokenRepository,
                                        AccessTokenCutoffRepository cutoffRepository,
                                        JwtService jwtService) {
        this.revokedTokenRepository = revokedTokenRepository;
        this.cutoffRepository = cutoffRepository;
        this.jwtService = jwtService;
    }

    /**
     * Revokes all of the user's current access tokens.
     *
     * @param presentedAccessToken the token sent with the logout request, or {@code null}
     */
    @Transactional
    public void revokeAll(String username, String presentedAccessToken) {
        raiseCutoff(username, Instant.now().truncatedTo(ChronoUnit.SECONDS));

        if (presentedAccessToken != null) {
            try {
                String tokenId = jwtService.extractTokenId(presentedAccessToken);
                if (tokenId != null && username.equals(jwtService.extractUsername(presentedAccessToken))) {
                    revokedTokenRepository.save(new RevokedAccessToken(
                            tokenId, username, jwtService.extractExpiration(presentedAccessToken)));
                }
            } catch (JwtException | IllegalArgumentException e) {
                log.debug("Presented token could not be parsed, only the cutoff applies: {}", e.getMessage());
            }
        }
        log.info("Revoked access tokens for user: {}", username);
    }

    /**
     * Revokes every token issued to the username up to and including the current second (the refresh
     * flow checks the same cutoff, so this covers refresh tokens too). Used when the account is deleted
     * or its password changed; it joins the caller's transaction so the change and the revocation commit
     * or roll back together.
     */
    @Transactional
    public void revokeAllIncludingCurrentSecond(String username) {
        // iat has second precision: "iat < now + 1s" covers every token issued up to and including now
        raiseCutoff(username, Instant.now().truncatedTo(ChronoUnit.SECONDS).plusSeconds(1));
        log.info("Revoked all tokens issued so far for user: {}", username);
    }

    /**
     * Password change: like {@link #revokeAllIncludingCurrentSecond}, plus the following second. A login
     * that read the old password hash just before the change committed is still running BCrypt
     * (about 0.25 s) and may mint its token after the next second has begun; with a one-second cutoff
     * that token would survive for 24 h. Logins are refused (429) until the cutoff has passed: at most 2 s.
     */
    @Transactional
    public void revokeAllForPasswordChange(String username) {
        raiseCutoff(username, Instant.now().truncatedTo(ChronoUnit.SECONDS).plusSeconds(2));
        log.info("Revoked all tokens issued so far for user (password change): {}", username);
    }

    /**
     * Seconds until a token issued now would be accepted: 0 normally, 1 or 2 right after an inclusive
     * revocation (a token minted then has an {@code iat} before the cutoff and would be rejected at once).
     */
    @Transactional(readOnly = true)
    public long secondsUntilNewTokensAccepted(String username) {
        Instant now = Instant.now();
        return cutoffRepository.findById(username)
                .map(AccessTokenCutoff::getRevokedBefore)
                .filter(revokedBefore -> revokedBefore.isAfter(now))
                .map(revokedBefore -> (Duration.between(now, revokedBefore).toMillis() + 999) / 1000)
                .orElse(0L);
    }

    private void raiseCutoff(String username, Instant revokedBefore) {
        boolean alreadyLater = cutoffRepository.findById(username)
                .map(existing -> !existing.getRevokedBefore().isBefore(revokedBefore))
                .orElse(false);
        if (!alreadyLater) {
            cutoffRepository.save(new AccessTokenCutoff(username, revokedBefore));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isRevoked(String tokenId, String username, Instant issuedAt) {
        if (tokenId != null && revokedTokenRepository.existsById(tokenId)) {
            return true;
        }
        return issuedAt != null && cutoffRepository.findById(username)
                .map(cutoff -> issuedAt.isBefore(cutoff.getRevokedBefore()))
                .orElse(false);
    }

    /** Drops rows that can no longer match an unexpired token. */
    @Scheduled(fixedDelayString = "${app.jwt.revocation-cleanup-interval:3600000}")
    @Transactional
    public void purgeExpired() {
        Instant now = Instant.now();
        int tokens = revokedTokenRepository.deleteExpired(now);
        // Every token issued before a cutoff older than the token lifetime has expired already
        int cutoffs = cutoffRepository.deleteOlderThan(now.minusMillis(jwtService.getExpirationMs()));
        if (tokens + cutoffs > 0) {
            log.info("Purged {} revoked access tokens and {} cutoffs", tokens, cutoffs);
        }
    }
}
