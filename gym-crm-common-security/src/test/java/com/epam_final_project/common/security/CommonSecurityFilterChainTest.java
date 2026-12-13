package com.epam_final_project.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Drives the shared {@link CommonSecurityAutoConfiguration#jwtSecurityFilterChain} through MockMvc, as an
 * auto-configuration (nothing imports it): public paths (common ones plus the app's {@link PublicPaths}),
 * protected paths, token types and the optional revocation hook.
 */
@SpringBootTest(classes = CommonSecurityFilterChainTest.TestApp.class)
@AutoConfigureMockMvc
class CommonSecurityFilterChainTest {

    static final String REVOKED_USER = "revoked.user";

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(Endpoints.class)
    static class TestApp {

        /** The main app's list (see gym-crm-main's PublicEndpointsConfig). */
        @Bean
        PublicPaths appPublicPaths() {
            return PublicPaths.of("/api-docs", "/api-docs/**", "/api/auth/login", "/api/auth/refresh", "/api/auth/logout",
                    "/api/trainees", "/api/trainers", "/api/training_types");
        }

        @Bean
        JwtService jwtService() {
            return new JwtService("test-secret-key-for-testing-purposes-only-32-chars-min", 3_600_000L, 604_800_000L);
        }

        @Bean
        UserDetailsService userDetailsService() {
            return username -> {
                if (username.startsWith("ghost")) {
                    throw new UsernameNotFoundException(username);
                }
                return new GymUserDetails(username, "pw", UserType.TRAINEE, true);
            };
        }

        /** Revokes every token of {@link #REVOKED_USER}; picked up by the auto-configuration via ObjectProvider. */
        @Bean
        AccessTokenRevocationChecker revocationChecker() {
            return (tokenId, username, issuedAt) -> REVOKED_USER.equals(username);
        }
    }

    @RestController
    static class Endpoints {
        @GetMapping({"/api/private", "/api-docs", "/api-docs/swagger-config", "/swagger-ui.html",
                "/swagger-ui/index.html", "/v3/api-docs", "/actuator/health", "/api/training_types"})
        String get() {
            return "ok";
        }

        @PostMapping({"/api/trainees", "/api/trainers", "/api/auth/login", "/api/auth/refresh", "/api/auth/logout"})
        String post() {
            return "ok";
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    private String bearer(String username) {
        return "Bearer " + jwtService.generateToken(new GymUserDetails(username, "pw", UserType.TRAINEE, true));
    }

    @Test
    void publicEndpoints_shouldNotRequireToken() throws Exception {
        for (String path : new String[]{"/api-docs", "/api-docs/swagger-config", "/swagger-ui.html",
                "/swagger-ui/index.html", "/v3/api-docs", "/actuator/health", "/api/training_types"}) {
            mockMvc.perform(get(path)).andExpect(status().isOk());
        }
        for (String path : new String[]{"/api/trainees", "/api/trainers", "/api/auth/login",
                "/api/auth/refresh", "/api/auth/logout"}) {
            mockMvc.perform(post(path)).andExpect(status().isOk());
        }
    }

    @Test
    void protectedEndpoint_shouldReturn401_withoutToken() throws Exception {
        mockMvc.perform(get("/api/private")).andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpoint_shouldReturn200_withAccessToken() throws Exception {
        mockMvc.perform(get("/api/private").header("Authorization", bearer("jane")))
                .andExpect(status().isOk());
    }

    @Test
    void protectedEndpoint_shouldReturn401_withRefreshToken() throws Exception {
        String refresh = jwtService.generateRefreshToken(new GymUserDetails("jane", "pw", UserType.TRAINEE, true));

        mockMvc.perform(get("/api/private").header("Authorization", "Bearer " + refresh))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpoint_shouldReturn401_withServiceToken() throws Exception {
        mockMvc.perform(get("/api/private")
                        .header("Authorization", "Bearer " + jwtService.generateServiceToken("trainer-workload-service")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpoint_shouldReturn401_withRevokedToken() throws Exception {
        mockMvc.perform(get("/api/private").header("Authorization", bearer(REVOKED_USER)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpoint_shouldReturn401_whenUserNoLongerExists() throws Exception {
        mockMvc.perform(get("/api/private").header("Authorization", bearer("ghost.user")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpoint_shouldReturn401_withMalformedToken() throws Exception {
        mockMvc.perform(get("/api/private").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void revocationHook_receivesIssuedAt() {
        // Sanity check of the contract the hook relies on: iat is whole seconds
        Instant iat = jwtService.extractIssuedAt(jwtService.generateToken(
                new GymUserDetails("jane", "pw", UserType.TRAINEE, true)));
        assertEquals(0, iat.getNano());
    }

    @Autowired
    private ApplicationContext context;

    @Autowired
    private FilterChainProxy filterChainProxy;

    @Test
    void wiring_shouldInstallExactlyTheSharedChain_withTheJwtFilterOnlyInsideIt() {
        assertEquals(Set.of("jwtSecurityFilterChain"), context.getBeansOfType(SecurityFilterChain.class).keySet());
        assertEquals(1, filterChainProxy.getFilterChains().size());
        assertEquals(1, filterChainProxy.getFilterChains().get(0).getFilters().stream()
                .filter(JwtAuthenticationFilter.class::isInstance).count());

        // one JWT filter bean, and Boot must not also register it with the servlet container
        assertEquals(1, context.getBeansOfType(JwtAuthenticationFilter.class).size());
        @SuppressWarnings("unchecked")
        FilterRegistrationBean<JwtAuthenticationFilter> registration =
                context.getBean("jwtAuthenticationFilterRegistration", FilterRegistrationBean.class);
        assertSame(context.getBean(JwtAuthenticationFilter.class), registration.getFilter());
        assertFalse(registration.isEnabled());
    }

    @Test
    void pathOutsideThePublicLists_shouldRequireToken() throws Exception {
        mockMvc.perform(post("/api/private")).andExpect(status().isUnauthorized());
    }
}
