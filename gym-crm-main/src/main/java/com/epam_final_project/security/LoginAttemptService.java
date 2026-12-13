package com.epam_final_project.security;

import com.epam_final_project.exception.TooManyRequestsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Brute-force protection for login and password change.
 * <p>
 * Failures are counted per <b>(username, client IP)</b>: {@code max-failed-attempts} (3) failures lock that
 * pair for {@code lockout-duration-minutes} (5). Someone who guesses a username ({@code First.Last}) can
 * therefore only lock it for their own address, not for its owner. A second counter per <b>client IP</b>
 * across all usernames ({@code max-failed-attempts-per-ip}, 20, in the same window) stops password
 * spraying from one address. While either is locked every attempt gets 429 without the password being
 * checked.
 * <p>
 * The client IP is {@code HttpServletRequest.getRemoteAddr()}. {@code X-Forwarded-For} is deliberately not
 * trusted: nothing sits in front of the app here, so any client could set it. Behind a reverse proxy,
 * configure {@code server.forward-headers-strategy} and the proxy's trusted addresses instead, or every
 * client shares the proxy's address.
 * <p>
 * Failures for unknown usernames are stored the same way (a lockout must not reveal whether an account
 * exists); the per-IP cap bounds how many rows one address can create, and expired rows are purged.
 */
@Service
public class LoginAttemptService {

    private static final Logger log = LoggerFactory.getLogger(LoginAttemptService.class);

    static final String LOCKED_MESSAGE = "Too many failed attempts. Try again later.";
    private static final int MAX_WRITE_ATTEMPTS = 3;

    private final LoginAttemptRepository attemptRepository;
    private final LoginIpAttemptRepository ipAttemptRepository;
    private final TransactionTemplate requiresNewTransaction;
    private final int maxAttempts;
    private final int maxAttemptsPerIp;
    private final Duration lockout;
    private final Clock clock;

    @Autowired
    public LoginAttemptService(
            LoginAttemptRepository attemptRepository,
            LoginIpAttemptRepository ipAttemptRepository,
            PlatformTransactionManager transactionManager,
            @Value("${app.security.max-failed-attempts:3}") int maxAttempts,
            @Value("${app.security.max-failed-attempts-per-ip:20}") int maxAttemptsPerIp,
            @Value("${app.security.lockout-duration-minutes:5}") int lockoutMinutes
    ) {
        this(attemptRepository, ipAttemptRepository, transactionManager, maxAttempts, maxAttemptsPerIp,
                lockoutMinutes, Clock.systemUTC());
    }

    LoginAttemptService(
            LoginAttemptRepository attemptRepository,
            LoginIpAttemptRepository ipAttemptRepository,
            PlatformTransactionManager transactionManager,
            int maxAttempts,
            int maxAttemptsPerIp,
            int lockoutMinutes,
            Clock clock
    ) {
        this.attemptRepository = attemptRepository;
        this.ipAttemptRepository = ipAttemptRepository;
        this.requiresNewTransaction = new TransactionTemplate(transactionManager);
        this.requiresNewTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.maxAttempts = maxAttempts;
        this.maxAttemptsPerIp = maxAttemptsPerIp;
        this.lockout = Duration.ofMinutes(lockoutMinutes);
        this.clock = clock;
    }

    /**
     * @throws TooManyRequestsException (429, generic message, Retry-After) if the client IP or the
     *                                  (username, IP) pair is locked
     */
    public void checkNotLocked(String username, String clientIp) {
        Instant now = clock.instant();
        Instant ipLock = ipAttemptRepository.findById(clientIp)
                .map(attempt -> attempt.activeLockUntil(now))
                .orElse(null);
        Instant pairLock = attemptRepository.findByUsernameAndIpAddress(username, clientIp)
                .map(attempt -> attempt.activeLockUntil(now))
                .orElse(null);
        Instant lockedUntil = later(ipLock, pairLock);
        if (lockedUntil != null) {
            long seconds = (Duration.between(now, lockedUntil).toMillis() + 999) / 1000;
            throw new TooManyRequestsException(LOCKED_MESSAGE, seconds);
        }
    }

    /**
     * Counts a failure for the (username, IP) pair and for the IP. Commits in a transaction of its own:
     * the failing request rolls its own transaction back, which must not undo the count.
     */
    public void recordFailure(String username, String clientIp) {
        for (int attempt = 1; ; attempt++) {
            try {
                requiresNewTransaction.executeWithoutResult(status -> doRecordFailure(username, clientIp));
                return;
            } catch (DataIntegrityViolationException | ConcurrencyFailureException e) {
                // Two first failures for one key raced to insert the row (or a lock wait gave up):
                // the next try finds the committed row and locks it.
                if (attempt >= MAX_WRITE_ATTEMPTS) {
                    throw e;
                }
                log.debug("Retrying failed-attempt update after a concurrent write: {}", e.getMessage());
            }
        }
    }

    private void doRecordFailure(String username, String clientIp) {
        Instant now = clock.instant();
        // Always pair row first, then IP row: one lock order everywhere, so no deadlocks
        LoginAttempt pair = attemptRepository.findForUpdate(username, clientIp)
                .orElseGet(() -> new LoginAttempt(username, clientIp, now));
        pair.registerFailure(now, maxAttempts, lockout);
        attemptRepository.saveAndFlush(pair);

        LoginIpAttempt perIp = ipAttemptRepository.findForUpdate(clientIp)
                .orElseGet(() -> new LoginIpAttempt(clientIp, now));
        perIp.registerFailure(now, maxAttemptsPerIp, lockout);
        ipAttemptRepository.saveAndFlush(perIp);

        if (pair.activeLockUntil(now) != null || perIp.activeLockUntil(now) != null) {
            log.warn("Login locked for user {} from {} (pair failures: {}, IP failures: {})",
                    username, clientIp, pair.getFailedAttempts(), perIp.getFailedAttempts());
        }
    }

    /**
     * Clears the (username, IP) counter after the password was proven (login or password change). The
     * per-IP counter is left alone, so one correct password doesn't hide a spraying run.
     */
    @Transactional
    public void recordSuccess(String username, String clientIp) {
        attemptRepository.deleteByUsernameAndIpAddress(username, clientIp);
    }

    /** Forgets every counter of the username (account deleted: the name may be handed out again). */
    @Transactional
    public void deleteAllFor(String username) {
        attemptRepository.deleteByUsername(username);
    }

    /** Drops rows whose lock has run out or whose window has passed; they no longer affect anything. */
    @Scheduled(fixedDelayString = "${app.security.attempt-cleanup-interval:600000}")
    @Transactional
    public void purgeExpired() {
        Instant now = clock.instant();
        Instant windowStartedBefore = now.minus(lockout);
        int pairs = attemptRepository.deleteExpired(now, windowStartedBefore);
        int ips = ipAttemptRepository.deleteExpired(now, windowStartedBefore);
        if (pairs + ips > 0) {
            log.info("Purged {} expired login-failure rows and {} per-IP rows", pairs, ips);
        }
    }

    private static Instant later(Instant a, Instant b) {
        if (a == null) {
            return b;
        }
        return b == null || a.isAfter(b) ? a : b;
    }
}
