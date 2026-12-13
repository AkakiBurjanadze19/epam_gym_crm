package com.epam_final_project.integration;

import com.epam_final_project.common.security.JwtAuthenticationFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The main app runs exactly one security chain: the shared one from gym-crm-common-security's
 * auto-configuration, with the app's public paths contributed by {@code PublicEndpointsConfig}.
 * Same context configuration as {@link TokenRevocationIntegrationTest}, so the context is shared.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        // own in-memory database, so this context can't disturb the schema of other test contexts
        "spring.datasource.url=jdbc:h2:mem:token_revocation_it;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityWiringIntegrationTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private FilterChainProxy filterChainProxy;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void exactlyOneChain_theSharedOne_withTheJwtFilterOnce() {
        assertEquals(Set.of("jwtSecurityFilterChain"), context.getBeansOfType(SecurityFilterChain.class).keySet());
        assertEquals(1, filterChainProxy.getFilterChains().size());
        assertEquals(1, filterChainProxy.getFilterChains().get(0).getFilters().stream()
                .filter(JwtAuthenticationFilter.class::isInstance).count());
    }

    @Test
    void jwtFilter_isOneBean_andNotRegisteredWithTheServletContainer() {
        assertEquals(Set.of("jwtAuthenticationFilter"), context.getBeansOfType(JwtAuthenticationFilter.class).keySet());
        FilterRegistrationBean<?> registration =
                context.getBean("jwtAuthenticationFilterRegistration", FilterRegistrationBean.class);
        assertSame(context.getBean(JwtAuthenticationFilter.class), registration.getFilter());
        assertFalse(registration.isEnabled());
    }

    @Test
    void trainingTypes_shouldBePublic() throws Exception {
        mockMvc.perform(get("/api/training_types")).andExpect(status().isOk());
    }

    /** Whether these exist depends on the profile (the test profile turns actuator off); they are never 401. */
    @ParameterizedTest
    @ValueSource(strings = {"/api-docs", "/api-docs/swagger-config", "/v3/api-docs", "/swagger-ui.html",
            "/swagger-ui/index.html", "/actuator/health", "/actuator/info", "/actuator/prometheus"})
    void docsAndProbes_shouldNotRequireToken(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(result -> assertNotEquals(401, result.getResponse().getStatus()));
    }

    @Test
    void registration_shouldBePublic() throws Exception {
        // reaches validation (400), not the entry point (401)
        mockMvc.perform(post("/api/trainees").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/trainers").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/trainees/some.user", "/api/trainers/some.user", "/api/trainings/trainee/some.user",
            "/api/trainers/some.user/workload", "/actuator/metrics"})
    void protectedEndpoints_shouldReturn401_withoutToken(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
    }
}
