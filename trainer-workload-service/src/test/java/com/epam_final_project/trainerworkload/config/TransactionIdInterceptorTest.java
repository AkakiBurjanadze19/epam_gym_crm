package com.epam_final_project.trainerworkload.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionIdInterceptorTest {

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    private TransactionIdInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new TransactionIdInterceptor();
        MDC.clear();
    }

    @Test
    void preHandle_shouldGenerateTransactionId() throws Exception {
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/test");
        when(request.getQueryString()).thenReturn(null);

        boolean result = interceptor.preHandle(request, response, null);

        assertTrue(result);
        String transactionId = MDC.get("transactionId");
        assertNotNull(transactionId);
        assertTrue(transactionId.matches("[0-9a-f-]{36}")); // UUID format
    }

    @Test
    void preHandle_shouldContinueTheCallersTransaction_whenItSendsAUsableId() throws Exception {
        when(request.getHeader("X-Transaction-ID")).thenReturn("3f2b8c1e-5d4a-4b7f-9e1c-2a6d8f0b4c3e");
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/trainer-workload/summary/jane.trainer");

        interceptor.preHandle(request, response, null);

        assertEquals("3f2b8c1e-5d4a-4b7f-9e1c-2a6d8f0b4c3e", MDC.get("transactionId"));
        verify(response).setHeader("X-Transaction-ID", "3f2b8c1e-5d4a-4b7f-9e1c-2a6d8f0b4c3e");
    }

    @Test
    void preHandle_shouldStartANewTransaction_whenTheCallersIdIsUnsafe() throws Exception {
        when(request.getHeader("X-Transaction-ID")).thenReturn("x\nINFO forged line");
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/trainer-workload/summary/jane.trainer");

        interceptor.preHandle(request, response, null);

        String transactionId = MDC.get("transactionId");
        assertTrue(transactionId.matches("[0-9a-f-]{36}"), transactionId);
        verify(response).setHeader("X-Transaction-ID", transactionId);
    }

    @Test
    void preHandle_shouldSetTransactionIdInResponseHeader() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getRequestURI()).thenReturn("/api/workload");
        when(request.getQueryString()).thenReturn("param=value");

        interceptor.preHandle(request, response, null);

        verify(response).setHeader(eq("X-Transaction-ID"), anyString());
    }

    @Test
    void preHandle_shouldStoreStartTimeInRequestAttribute() throws Exception {
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/test");
        when(request.getQueryString()).thenReturn(null);

        interceptor.preHandle(request, response, null);

        verify(request).setAttribute(eq("transactionStartTime"), anyLong());
    }

    @Test
    void afterCompletion_shouldLogAndClearMDC() throws Exception {
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/test");
        when(request.getQueryString()).thenReturn(null);
        when(response.getStatus()).thenReturn(200);

        // First call preHandle to set up MDC
        interceptor.preHandle(request, response, null);
        String transactionId = MDC.get("transactionId");

        // Then call afterCompletion
        interceptor.afterCompletion(request, response, null, null);

        // MDC should be cleared
        assertNull(MDC.get("transactionId"));
        verify(request).removeAttribute("transactionStartTime");
    }

    @Test
    void afterCompletion_shouldHandleException() throws Exception {
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/test");
        when(request.getQueryString()).thenReturn(null);
        when(response.getStatus()).thenReturn(500);

        interceptor.preHandle(request, response, null);
        Exception ex = new RuntimeException("Test exception");
        interceptor.afterCompletion(request, response, null, ex);

        assertNull(MDC.get("transactionId"));
    }

    @Test
    void afterCompletion_shouldHandleNullStartTime() throws Exception {
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/test");
        when(request.getQueryString()).thenReturn(null);
        when(response.getStatus()).thenReturn(200);

        // Call afterCompletion without preHandle
        interceptor.afterCompletion(request, response, null, null);

        // Should not throw exception
        assertNull(MDC.get("transactionId"));
    }

    @Test
    void preHandle_shouldLogFullUriWithQueryString() throws Exception {
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/test");
        when(request.getQueryString()).thenReturn("page=1&size=10");

        interceptor.preHandle(request, response, null);

        // Just verify no exception and MDC is set
        assertNotNull(MDC.get("transactionId"));
    }
}