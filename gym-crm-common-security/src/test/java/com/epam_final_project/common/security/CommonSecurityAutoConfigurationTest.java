package com.epam_final_project.common.security;

import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.cors.CorsConfigurationSource;

import java.util.Collections;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CommonSecurityAutoConfigurationTest {

    @Test
    void passwordEncoder_shouldReturnBCryptPasswordEncoder() {
        CommonSecurityAutoConfiguration config = new CommonSecurityAutoConfiguration();
        PasswordEncoder encoder = config.passwordEncoder();

        assertNotNull(encoder);
        assertTrue(encoder instanceof BCryptPasswordEncoder);
    }

    @Test
    void passwordEncoder_shouldEncodeAndMatch() {
        CommonSecurityAutoConfiguration config = new CommonSecurityAutoConfiguration();
        PasswordEncoder encoder = config.passwordEncoder();

        String rawPassword = "testPassword123";
        String encodedPassword = encoder.encode(rawPassword);

        assertTrue(encoder.matches(rawPassword, encodedPassword));
        assertFalse(encoder.matches("wrongPassword", encodedPassword));
    }

    @Test
    void passwordEncoder_shouldUseStrength12() {
        CommonSecurityAutoConfiguration config = new CommonSecurityAutoConfiguration();
        PasswordEncoder encoder = config.passwordEncoder();

        assertTrue(encoder instanceof BCryptPasswordEncoder);
        BCryptPasswordEncoder bcryptEncoder = (BCryptPasswordEncoder) encoder;
        // Verify strength by encoding - should take measurable time with strength 12
        String encoded = encoder.encode("test");
        assertTrue(encoded.startsWith("$2a$12$") || encoded.startsWith("$2b$12$") || encoded.startsWith("$2y$12$"));
    }

    @Test
    void corsConfigurationSource_shouldReturnConfiguration() {
        CommonSecurityAutoConfiguration config = new CommonSecurityAutoConfiguration();
        CorsConfigurationSource corsSource = config.corsConfigurationSource();

        assertNotNull(corsSource);
        var corsConfig = corsSource.getCorsConfiguration(new MockHttpServletRequest());
        assertNotNull(corsConfig);
        assertTrue(corsConfig.getAllowedOrigins().contains("http://localhost:3000"));
        assertTrue(corsConfig.getAllowedMethods().contains("GET"));
        assertTrue(corsConfig.getAllowedMethods().contains("POST"));
    }

    @Test
    void corsConfigurationSource_shouldHaveAllowedHeaders() {
        CommonSecurityAutoConfiguration config = new CommonSecurityAutoConfiguration();
        CorsConfigurationSource corsSource = config.corsConfigurationSource();
        var corsConfig = corsSource.getCorsConfiguration(new MockHttpServletRequest());

        assertTrue(corsConfig.getAllowedHeaders().contains("*"));
        assertEquals(3600L, corsConfig.getMaxAge());
    }

    @Test
    void corsConfigurationSource_shouldHaveAllAllowedMethods() {
        CommonSecurityAutoConfiguration config = new CommonSecurityAutoConfiguration();
        CorsConfigurationSource corsSource = config.corsConfigurationSource();
        var corsConfig = corsSource.getCorsConfiguration(new MockHttpServletRequest());

        assertTrue(corsConfig.getAllowedMethods().contains("GET"));
        assertTrue(corsConfig.getAllowedMethods().contains("POST"));
        assertTrue(corsConfig.getAllowedMethods().contains("PUT"));
        assertTrue(corsConfig.getAllowedMethods().contains("PATCH"));
        assertTrue(corsConfig.getAllowedMethods().contains("DELETE"));
        assertTrue(corsConfig.getAllowedMethods().contains("OPTIONS"));
    }

    @Test
    void corsConfigurationSource_shouldHaveAllowedOrigins() {
        CommonSecurityAutoConfiguration config = new CommonSecurityAutoConfiguration();
        CorsConfigurationSource corsSource = config.corsConfigurationSource();
        var corsConfig = corsSource.getCorsConfiguration(new MockHttpServletRequest());

        assertTrue(corsConfig.getAllowedOrigins().contains("http://localhost:3000"));
        assertTrue(corsConfig.getAllowedOrigins().contains("http://localhost:8080"));
        assertTrue(corsConfig.getAllowedOrigins().contains("http://localhost:8081"));
    }

    @Test
    void corsConfigurationSource_shouldAllowCredentials() {
        CommonSecurityAutoConfiguration config = new CommonSecurityAutoConfiguration();
        CorsConfigurationSource corsSource = config.corsConfigurationSource();
        var corsConfig = corsSource.getCorsConfiguration(new MockHttpServletRequest());

        assertTrue(corsConfig.getAllowCredentials());
    }

    @Test
    void jwtAuthenticationFilterBean_shouldBeCreated() {
        CommonSecurityAutoConfiguration config = new CommonSecurityAutoConfiguration();
        JwtService jwtService = new JwtService(
                "test-secret-key-for-testing-purposes-only-32-chars-min",
                3600000L,
                604800000L
        );
        UserDetailsService userDetailsService = username -> new User(username, "password", Collections.emptyList());

        var filter = config.jwtAuthenticationFilter(jwtService, userDetailsService,
                new StaticListableBeanFactory().getBeanProvider(AccessTokenRevocationChecker.class));

        assertNotNull(filter);
    }

    @Test
    void jwtAuthenticationFilterBean_shouldBeCreatedWithDifferentParams() {
        CommonSecurityAutoConfiguration config = new CommonSecurityAutoConfiguration();
        JwtService jwtService = new JwtService(
                "another-secret-key-for-testing-purposes-only-32-chars-min",
                7200000L,
                1209600000L
        );
        UserDetailsService userDetailsService = username -> new User(username, "password", Collections.emptyList());

        var filter = config.jwtAuthenticationFilter(jwtService, userDetailsService,
                new StaticListableBeanFactory().getBeanProvider(AccessTokenRevocationChecker.class));

        assertNotNull(filter);
    }

    // ---- as an auto-configuration, in a context -------------------------------------------------------

    private static final String[] JWT_PROPERTIES = {
            "app.jwt.secret=test-secret-key-for-testing-purposes-only-32-chars-min", "app.jwt.expiration=3600000"};

    private final WebApplicationContextRunner contextRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CommonSecurityAutoConfiguration.class,
                    SecurityAutoConfiguration.class, WebMvcAutoConfiguration.class,
                    DispatcherServletAutoConfiguration.class))
            .withPropertyValues(JWT_PROPERTIES)
            .withBean(UserDetailsService.class, () -> username -> new User(username, "pw", Collections.emptyList()));

    @Test
    void autoConfiguration_shouldProvideTheSharedChainAndBeans_whenTheAppDefinesNone() {
        contextRunner.run(context -> {
            assertNull(context.getStartupFailure());
            // runs before Boot's security auto-configuration, so Boot's default chain is not installed
            assertEquals(Set.of("jwtSecurityFilterChain"), context.getBeansOfType(SecurityFilterChain.class).keySet());
            assertEquals(Set.of("jwtAuthenticationFilter"), context.getBeansOfType(JwtAuthenticationFilter.class).keySet());
            assertEquals(1, context.getBeansOfType(JwtService.class).size());
            assertEquals(1, context.getBeansOfType(PasswordEncoder.class).size());
            assertFalse(context.getBean("jwtAuthenticationFilterRegistration", FilterRegistrationBean.class).isEnabled());
        });
    }

    @Test
    void autoConfiguration_shouldBackOff_whenTheAppDefinesItsOwnChainAndFilter() {
        contextRunner.withUserConfiguration(OwnChainConfig.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals(Set.of("ownChain"), context.getBeansOfType(SecurityFilterChain.class).keySet());
            assertEquals(Set.of("ownFilter"), context.getBeansOfType(JwtAuthenticationFilter.class).keySet());
            FilterRegistrationBean<?> registration =
                    context.getBean("jwtAuthenticationFilterRegistration", FilterRegistrationBean.class);
            assertSame(context.getBean("ownFilter"), registration.getFilter());
            assertFalse(registration.isEnabled());
        });
    }

    @Test
    void autoConfiguration_shouldUseTheAppsJwtService_whenDefined() {
        JwtService own = new JwtService("another-secret-key-for-testing-purposes-only-32-chars-min", 1000L, 2000L);
        contextRunner.withBean("ownJwtService", JwtService.class, () -> own).run(context -> {
            assertEquals(1, context.getBeansOfType(JwtService.class).size());
            assertSame(own, context.getBean(JwtService.class));
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class OwnChainConfig {
        @Bean
        JwtAuthenticationFilter ownFilter(JwtService jwtService, UserDetailsService userDetailsService) {
            return new JwtAuthenticationFilter(jwtService, userDetailsService, "some-service");
        }

        @Bean
        SecurityFilterChain ownChain(HttpSecurity http, JwtAuthenticationFilter ownFilter) throws Exception {
            return http.securityMatcher("/own/**")
                    .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                    .addFilterBefore(ownFilter, UsernamePasswordAuthenticationFilter.class)
                    .build();
        }
    }
}
