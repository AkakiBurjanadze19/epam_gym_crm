package com.epam_final_project.trainerworkload.logging;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Transaction IDs that tie together the log lines of one business transaction across services: the main app
 * creates one per request ({@code X-Transaction-ID} header), stores it on the outbox row and sends it as the
 * {@value #MESSAGE_PROPERTY} property of the workload message; this service puts it into the MDC
 * ({@value #MDC_KEY}), which the log pattern prints on every line.
 * <p>
 * Values from outside are only reused when they look like an ID (at most 64 letters, digits, {@code . _ : -}),
 * so a crafted header can't inject line breaks or fake entries into the log; otherwise a new UUID is used.
 */
public final class TransactionIds {

    public static final String MDC_KEY = "transactionId";
    public static final String HEADER = "X-Transaction-ID";
    public static final String MESSAGE_PROPERTY = "transactionId";

    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._:-]{1,64}");

    private TransactionIds() {
    }

    public static boolean isUsable(Object candidate) {
        return candidate instanceof String text && SAFE_ID.matcher(text).matches();
    }

    /** {@code candidate} if it is usable, otherwise a new random ID. */
    public static String reuseOrCreate(Object candidate) {
        return isUsable(candidate) ? (String) candidate : newId();
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }
}
