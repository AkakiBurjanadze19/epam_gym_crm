package com.epam_final_project.trainerworkload.config;

import com.epam_final_project.trainerworkload.logging.TransactionIds;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Transaction-level logging of REST calls: {@code [TRANSACTION START]} / {@code [TRANSACTION END]} with the
 * transaction ID in the MDC for every line in between. The ID is the caller's {@code X-Transaction-ID} (the main
 * app sends the ID of the request that asked for the summary) when it is usable, otherwise a new one; it is
 * echoed in the response header.
 */
@Component
public class TransactionIdInterceptor implements HandlerInterceptor {
    private static final Logger log = LoggerFactory.getLogger(TransactionIdInterceptor.class);
    private static final String TRANSACTION_ID_KEY = TransactionIds.MDC_KEY;
    private static final String START_TIME_ATTRIBUTE = "transactionStartTime";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // Continue the caller's transaction when it sent a usable ID, otherwise start a new one
        String transactionId = TransactionIds.reuseOrCreate(request.getHeader(TransactionIds.HEADER));

        // Store in MDC
        MDC.put(TRANSACTION_ID_KEY, transactionId);

        // Store start time for duration calculation
        long startTime = System.currentTimeMillis();
        request.setAttribute(START_TIME_ATTRIBUTE, startTime);

        // Log incoming request (Transaction level logging)
        String method = request.getMethod();
        String requestURI = request.getRequestURI();
        String queryString = request.getQueryString();
        String fullUri = queryString != null ? requestURI + "?" + queryString : requestURI;

        log.info("[TRANSACTION START] method={} uri={} transactionId={}", method, fullUri, transactionId);

        // Add transaction ID to response header for downstream propagation
        response.setHeader(TransactionIds.HEADER, transactionId);

        return true;
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception ex
    ) {
        try {
            // Calculate request duration
            Long startTime = (Long) request.getAttribute(START_TIME_ATTRIBUTE);
            long duration = (startTime != null) ? System.currentTimeMillis() - startTime : -1;

            // Log request completion (Transaction level logging)
            String method = request.getMethod();
            String requestURI = request.getRequestURI();
            String queryString = request.getQueryString();
            String fullUri = queryString != null ? requestURI + "?" + queryString : requestURI;
            int status = response.getStatus();

            if (ex != null) {
                log.error("[TRANSACTION END] method={} uri={} status={} duration={}ms transactionId={} - Exception: {}",
                        method, fullUri, status, duration, MDC.get(TRANSACTION_ID_KEY), ex.getMessage(), ex);
            } else {
                log.info("[TRANSACTION END] method={} uri={} status={} duration={}ms transactionId={}",
                        method, fullUri, status, duration, MDC.get(TRANSACTION_ID_KEY));
            }
        } finally {
            // Always clean up MDC to prevent memory leaks
            MDC.remove(TRANSACTION_ID_KEY);
            request.removeAttribute(START_TIME_ATTRIBUTE);
        }
    }
}