package com.epam_final_project.security;

import com.epam_final_project.exception.TooManyRequestsException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Real database (H2), real transactions; the clock is controlled so windows and locks can expire.
 * Limits: 3 failures per (username, IP), 6 per IP (small, to keep the tests short), 5 minutes.
 */
@SpringBootTest
@ActiveProfiles("test")
public class LoginAttemptServiceTest {

    private static final String IP_A = "10.0.0.1";
    private static final String IP_B = "10.0.0.2";

    @Autowired
    private LoginAttemptRepository attemptRepository;

    @Autowired
    private LoginIpAttemptRepository ipAttemptRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private MutableClock clock;
    private LoginAttemptService service;

    @BeforeEach
    public void setUp() {
        attemptRepository.deleteAll();
        ipAttemptRepository.deleteAll();
        clock = new MutableClock(Instant.parse("2026-06-01T10:00:00Z"));
        service = new LoginAttemptService(attemptRepository, ipAttemptRepository, transactionManager, 3, 6, 5, clock);
    }

    @AfterEach
    public void tearDown() {
        attemptRepository.deleteAll();
        ipAttemptRepository.deleteAll();
    }

    @Test
    public void recordFailure_shouldCountPerUsernameAndIp_andPerIp() {
        service.recordFailure("jane", IP_A);

        LoginAttempt pair = attemptRepository.findByUsernameAndIpAddress("jane", IP_A).orElseThrow();
        assertEquals(1, pair.getFailedAttempts());
        assertNull(pair.getLockedUntil());
        assertEquals(1, ipAttemptRepository.findById(IP_A).orElseThrow().getFailedAttempts());
        assertDoesNotThrow(() -> service.checkNotLocked("jane", IP_A));
    }

    @Test
    public void threeFailures_shouldLockOnlyThatUsernameFromThatIp() {
        for (int i = 0; i < 3; i++) {
            service.recordFailure("jane", IP_A);
        }

        TooManyRequestsException ex = assertThrows(TooManyRequestsException.class,
                () -> service.checkNotLocked("jane", IP_A));
        assertEquals(300, ex.getRetryAfterSeconds());
        assertEquals("Too many failed attempts. Try again later.", ex.getMessage());

        // Someone else's failures can't lock the owner out: other IPs and other usernames are unaffected
        assertDoesNotThrow(() -> service.checkNotLocked("jane", IP_B));
        assertDoesNotThrow(() -> service.checkNotLocked("john", IP_A));
    }

    @Test
    public void lock_shouldExpire_andCountingStartsOver() {
        for (int i = 0; i < 3; i++) {
            service.recordFailure("jane", IP_A);
        }
        clock.advance(Duration.ofMinutes(4));
        TooManyRequestsException ex = assertThrows(TooManyRequestsException.class,
                () -> service.checkNotLocked("jane", IP_A));
        assertEquals(60, ex.getRetryAfterSeconds());

        clock.advance(Duration.ofMinutes(1));
        assertDoesNotThrow(() -> service.checkNotLocked("jane", IP_A));

        service.recordFailure("jane", IP_A);
        LoginAttempt pair = attemptRepository.findByUsernameAndIpAddress("jane", IP_A).orElseThrow();
        assertEquals(1, pair.getFailedAttempts());
        assertNull(pair.getLockedUntil());
    }

    @Test
    public void failuresOutsideTheWindow_shouldNotAddUp() {
        service.recordFailure("jane", IP_A);
        service.recordFailure("jane", IP_A);
        clock.advance(Duration.ofMinutes(5));

        service.recordFailure("jane", IP_A);

        assertEquals(1, attemptRepository.findByUsernameAndIpAddress("jane", IP_A).orElseThrow().getFailedAttempts());
        assertDoesNotThrow(() -> service.checkNotLocked("jane", IP_A));
    }

    @Test
    public void perIpCap_shouldLockTheIpForEveryUsername() {
        // Password spraying: one failure each for many usernames (known or not)
        for (int i = 0; i < 6; i++) {
            service.recordFailure("user" + i, IP_A);
        }

        assertThrows(TooManyRequestsException.class, () -> service.checkNotLocked("someone.new", IP_A));
        assertThrows(TooManyRequestsException.class, () -> service.checkNotLocked("user0", IP_A));
        assertDoesNotThrow(() -> service.checkNotLocked("someone.new", IP_B));
    }

    @Test
    public void recordSuccess_shouldClearThePairButNotThePerIpCount() {
        service.recordFailure("jane", IP_A);
        service.recordFailure("jane", IP_B);
        service.recordFailure("john", IP_A);

        service.recordSuccess("jane", IP_A);

        assertTrue(attemptRepository.findByUsernameAndIpAddress("jane", IP_A).isEmpty());
        assertTrue(attemptRepository.findByUsernameAndIpAddress("jane", IP_B).isPresent());
        assertTrue(attemptRepository.findByUsernameAndIpAddress("john", IP_A).isPresent());
        assertEquals(2, ipAttemptRepository.findById(IP_A).orElseThrow().getFailedAttempts());
    }

    @Test
    public void deleteAllFor_shouldRemoveTheUsernameFromEveryIp() {
        for (int i = 0; i < 3; i++) {
            service.recordFailure("jane", IP_A);
        }
        service.recordFailure("jane", IP_B);
        service.recordFailure("john", IP_A);

        service.deleteAllFor("jane");

        assertTrue(attemptRepository.findByUsernameAndIpAddress("jane", IP_A).isEmpty());
        assertTrue(attemptRepository.findByUsernameAndIpAddress("jane", IP_B).isEmpty());
        assertTrue(attemptRepository.findByUsernameAndIpAddress("john", IP_A).isPresent());
        assertDoesNotThrow(() -> service.checkNotLocked("jane", IP_A));
    }

    @Test
    public void purgeExpired_shouldDropOnlyRowsThatNoLongerMatter() {
        for (int i = 0; i < 3; i++) {
            service.recordFailure("locked", IP_A);     // locked until 10:05
        }
        service.recordFailure("stale", IP_B);          // window ends 10:05
        clock.advance(Duration.ofMinutes(3));
        service.recordFailure("recent", IP_B);         // pair window 10:03-10:08; the IP_B window still starts 10:00

        clock.advance(Duration.ofMinutes(2));          // 10:05: lock and first windows are over
        service.purgeExpired();

        assertTrue(attemptRepository.findByUsernameAndIpAddress("locked", IP_A).isEmpty());
        assertTrue(attemptRepository.findByUsernameAndIpAddress("stale", IP_B).isEmpty());
        assertTrue(attemptRepository.findByUsernameAndIpAddress("recent", IP_B).isPresent(), "window ends 10:08");
        assertTrue(ipAttemptRepository.findById(IP_A).isEmpty());
        assertTrue(ipAttemptRepository.findById(IP_B).isEmpty(), "per-IP window started at 10:00");
    }

    @Test
    public void concurrentFailures_shouldAllBeCounted() throws Exception {
        LoginAttemptService unlimited =
                new LoginAttemptService(attemptRepository, ipAttemptRepository, transactionManager, 100, 100, 5, clock);
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    unlimited.recordFailure("jane", IP_A);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(threads, attemptRepository.findByUsernameAndIpAddress("jane", IP_A).orElseThrow().getFailedAttempts());
        assertEquals(threads, ipAttemptRepository.findById(IP_A).orElseThrow().getFailedAttempts());
    }

    /** A clock the test moves forward by hand. */
    private static final class MutableClock extends Clock {
        private volatile Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }
}
