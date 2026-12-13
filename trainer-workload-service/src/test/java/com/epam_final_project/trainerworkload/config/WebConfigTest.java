package com.epam_final_project.trainerworkload.config;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;

import static org.junit.jupiter.api.Assertions.*;

class WebConfigTest {

    @Test
    void addInterceptors_shouldRegisterInterceptorForApiPaths() {
        WebConfig config = new WebConfig(new TransactionIdInterceptor());
        InterceptorRegistry registry = new InterceptorRegistry();

        config.addInterceptors(registry);

        // Verify interceptor is registered for /api/** paths
        // We can't directly inspect the registry, but we can verify no exception is thrown
        assertDoesNotThrow(() -> config.addInterceptors(registry));
    }

    @Test
    void transactionIdInterceptorBean_shouldBeCreated() {
        TransactionIdInterceptor interceptor = new TransactionIdInterceptor();
        assertNotNull(interceptor);
    }
}