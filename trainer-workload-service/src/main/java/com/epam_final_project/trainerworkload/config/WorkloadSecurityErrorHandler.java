package com.epam_final_project.trainerworkload.config;

import com.epam_final_project.trainerworkload.exception.GlobalExceptionHandler.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDateTime;

/**
 * JSON 401/403 for requests the security chain rejects, in the same shape as {@link
 * com.epam_final_project.trainerworkload.exception.GlobalExceptionHandler}. They are written here, before Spring MVC
 * reads or validates anything, so an unauthenticated caller learns nothing about the request format.
 */
@Component
public class WorkloadSecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {
    private static final Logger log = LoggerFactory.getLogger(WorkloadSecurityErrorHandler.class);

    static final String UNAUTHORIZED_MESSAGE = "A valid service token is required";
    static final String FORBIDDEN_MESSAGE = "Access denied";

    private final ObjectMapper objectMapper;

    public WorkloadSecurityErrorHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** No valid service token (none, user token, expired, other audience): 401. */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        write(request, response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_MESSAGE);
    }

    /** Authenticated, but the path is not open to the caller: 403. */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        write(request, response, HttpStatus.FORBIDDEN, FORBIDDEN_MESSAGE);
    }

    private void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String message)
            throws IOException {
        log.warn("Rejected {} {}: {}", request.getMethod(), request.getRequestURI(), status.value());
        ErrorResponse body = ErrorResponse.builder()
                .timestamp(LocalDateTime.now())
                .status(status.value())
                .error(status.getReasonPhrase())
                .message(message)
                .path(request.getRequestURI())
                .transactionId(MDC.get("transactionId"))
                .build();
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
