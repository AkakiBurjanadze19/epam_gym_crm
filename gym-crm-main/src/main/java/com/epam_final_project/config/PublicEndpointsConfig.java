package com.epam_final_project.config;

import com.epam_final_project.common.security.PublicPaths;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The main app's anonymous endpoints. The security chain itself comes from gym-crm-common-security
 * ({@code CommonSecurityAutoConfiguration}), which also opens actuator health/info/prometheus and springdoc's
 * default Swagger paths; everything else needs a user access token.
 */
@Configuration
public class PublicEndpointsConfig {

    @Bean
    public PublicPaths gymCrmPublicPaths() {
        return PublicPaths.of(
                // OpenAPI spec at the custom springdoc.api-docs.path
                "/api-docs", "/api-docs/**",
                "/api/auth/login", "/api/auth/refresh", "/api/auth/logout",
                // registration (POST); the paths below them (profiles etc.) stay protected
                "/api/trainees", "/api/trainers",
                "/api/training_types");
    }
}
