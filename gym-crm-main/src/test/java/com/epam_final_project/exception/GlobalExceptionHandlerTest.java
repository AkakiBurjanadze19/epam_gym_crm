package com.epam_final_project.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final WebRequest webRequest = mock(WebRequest.class);

    @Test
    void handleEntityNotFound_shouldReturn404() {
        // Arrange
        EntityNotFoundException ex = new EntityNotFoundException("Trainee not found: john.smith");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainees/john.smith");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleEntityNotFound(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Trainee not found: john.smith", response.getBody().message());
        assertEquals(404, response.getBody().status());
    }

    @Test
    void handleAccessDenied_shouldReturn403() {
        // Arrange
        AccessDeniedException ex = new AccessDeniedException("Access denied");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainees/john.smith");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleAccessDenied(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Access denied", response.getBody().message());
        assertEquals(403, response.getBody().status());
    }

    @Test
    void handleIllegalArgument_shouldReturn400() {
        // Arrange
        IllegalArgumentException ex = new IllegalArgumentException("Invalid argument");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainees");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleIllegalArgument(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Invalid argument", response.getBody().message());
        assertEquals(400, response.getBody().status());
    }

    @Test
    void handleValidation_shouldReturn400WithFieldErrors() {
        // Arrange
        BindingResult bindingResult = mock(BindingResult.class);
        when(bindingResult.getFieldErrors()).thenReturn(Collections.singletonList(
                new FieldError("object", "field", "must not be blank")
        ));
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(null, bindingResult);
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainees");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleValidationErrors(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Validation failed", response.getBody().error());
        assertEquals(400, response.getBody().status());
        assertNotNull(response.getBody().details());
        assertEquals(1, response.getBody().details().size());
    }

    @Test
    void handleGenericException_shouldReturn500() {
        // Arrange
        Exception ex = new RuntimeException("Internal server error");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainees");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleGenericException(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("An unexpected error occurred", response.getBody().message());
        assertEquals(500, response.getBody().status());
    }

    @Test
    void handleAuthenticationException_shouldReturn401() {
        // Arrange
        AuthenticationException ex = new AuthenticationException("Bad credentials") {};
        when(webRequest.getDescription(false)).thenReturn("uri=/api/auth/login");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleAuthenticationException(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Authentication failed", response.getBody().error());
        assertEquals("Bad credentials", response.getBody().message());
        assertEquals(401, response.getBody().status());
    }

    @Test
    void handleConflict_shouldReturn409WithOwnMessage() {
        // Arrange
        ConflictException ex = new ConflictException("User with this name already exists as a trainer");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainees");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleConflict(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Conflict", response.getBody().error());
        assertEquals("User with this name already exists as a trainer", response.getBody().message());
        assertEquals(409, response.getBody().status());
    }

    @Test
    void handleTooManyRequests_shouldReturn429WithRetryAfter() {
        // Arrange
        TooManyRequestsException ex = new TooManyRequestsException("Too many failed attempts. Try again later.", 17);
        when(webRequest.getDescription(false)).thenReturn("uri=/api/auth/login");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleTooManyRequests(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, response.getStatusCode());
        assertEquals("17", response.getHeaders().getFirst("Retry-After"));
        assertNotNull(response.getBody());
        assertEquals(429, response.getBody().status());
        assertEquals("Too many failed attempts. Try again later.", response.getBody().message());
    }

    @Test
    void tooManyRequests_retryAfterIsAtLeastOneSecond() {
        assertEquals(1, new TooManyRequestsException("wait", 0).getRetryAfterSeconds());
    }

    @Test
    void handleIllegalState_shouldBeGeneric500_withoutItsMessage() {
        // Arrange: e.g. thrown by Spring, Hibernate or Jackson, or by our own code on a bug
        IllegalStateException ex = new IllegalStateException("Data corruption: username exists in both tables: x");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/auth/password");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleGenericException(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("An unexpected error occurred", response.getBody().message());
    }

    @Test
    void illegalStateException_shouldHaveNoDedicatedHandler() {
        boolean handled = java.util.Arrays.stream(GlobalExceptionHandler.class.getDeclaredMethods())
                .map(m -> m.getAnnotation(org.springframework.web.bind.annotation.ExceptionHandler.class))
                .filter(java.util.Objects::nonNull)
                .flatMap(a -> java.util.Arrays.stream(a.value()))
                .anyMatch(type -> type.isAssignableFrom(IllegalStateException.class) && type != Exception.class);
        assertFalse(handled, "IllegalStateException must fall through to the generic 500 handler");
    }

    @Test
    void handleSecurityException_shouldReturn403() {
        // Arrange
        SecurityException ex = new SecurityException("Security violation");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainees");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleSecurityException(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Forbidden", response.getBody().error());
        assertEquals("Security violation", response.getBody().message());
        assertEquals(403, response.getBody().status());
    }

    record SampleBody(String name, Integer duration) {}

    private static Exception jacksonFailure(String json) {
        try {
            new ObjectMapper().readValue(json, SampleBody.class);
        } catch (Exception e) {
            return e;
        }
        throw new AssertionError("Expected Jackson to reject: " + json);
    }

    @Test
    void handleMessageNotReadable_unknownField_shouldReturn400NamingField() {
        // Arrange
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException(
                "JSON parse error", jacksonFailure("{\"trainingType\":\"x\"}"), mock(HttpInputMessage.class));
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainings");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleMessageNotReadable(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Unknown field 'trainingType'", response.getBody().message());
        assertEquals(400, response.getBody().status());
    }

    @Test
    void handleMessageNotReadable_wrongValueType_shouldReturn400NamingField() {
        // Arrange
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException(
                "JSON parse error", jacksonFailure("{\"duration\":\"sixty\"}"), mock(HttpInputMessage.class));
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainings");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleMessageNotReadable(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Invalid value for field 'duration'", response.getBody().message());
    }

    @Test
    void handleMessageNotReadable_malformedJson_shouldReturn400WithGenericMessage() {
        // Arrange
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException(
                "JSON parse error", jacksonFailure("{not json"), mock(HttpInputMessage.class));
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainings");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleMessageNotReadable(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Malformed or missing request body", response.getBody().message());
    }

    @Test
    void handleTypeMismatch_shouldReturn400() {
        // Arrange
        MethodArgumentTypeMismatchException ex = new MethodArgumentTypeMismatchException(
                "abc", Long.class, "id", mock(MethodParameter.class), null);
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainings/abc");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleTypeMismatch(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Invalid value 'abc' for parameter 'id'", response.getBody().message());
    }

    @Test
    void handleMissingParameter_shouldReturn400() {
        // Arrange
        MissingServletRequestParameterException ex = new MissingServletRequestParameterException("username", "String");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainings");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleMissingParameter(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Missing required parameter 'username'", response.getBody().message());
    }

    @Test
    void handleNoResourceFound_shouldReturn404() {
        // Arrange
        NoResourceFoundException ex = new NoResourceFoundException(HttpMethod.GET, "api/unknown");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/unknown");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleNoResourceFound(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Resource not found", response.getBody().message());
        assertEquals("/api/unknown", response.getBody().path());
    }

    @Test
    void handleGenericException_springClientError_shouldKeepItsStatus() {
        // Arrange
        HttpRequestMethodNotSupportedException ex = new HttpRequestMethodNotSupportedException("PATCH");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainings");

        // Act
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleGenericException(ex, webRequest);

        // Assert
        assertEquals(HttpStatus.METHOD_NOT_ALLOWED, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(405, response.getBody().status());
        assertTrue(response.getBody().message().contains("PATCH"));
    }

    @Test
    void errorResponseRecord_shouldHaveCorrectFields() {
        // Act
        GlobalExceptionHandler.ErrorResponse response = new GlobalExceptionHandler.ErrorResponse(
                Instant.now(),
                404,
                "Not Found",
                "Entity not found",
                "/api/trainees/john.smith",
                Map.of("field", "error")
        );

        // Assert
        assertNotNull(response.timestamp());
        assertEquals(404, response.status());
        assertEquals("Not Found", response.error());
        assertEquals("Entity not found", response.message());
        assertEquals("/api/trainees/john.smith", response.path());
        assertEquals(Map.of("field", "error"), response.details());
    }

    @Test
    void handleWorkloadServiceUnavailable_shouldReturn503WithoutInternals() {
        when(webRequest.getDescription(false)).thenReturn("uri=/api/trainers/jane/workload");

        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleWorkloadServiceUnavailable(
                new WorkloadServiceException("Error reading workload summary: Connection refused"), webRequest);

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals(503, response.getBody().status());
        assertFalse(response.getBody().message().contains("Connection refused"));
    }
}
