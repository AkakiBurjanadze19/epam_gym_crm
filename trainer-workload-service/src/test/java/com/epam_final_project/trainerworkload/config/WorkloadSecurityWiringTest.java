package com.epam_final_project.trainerworkload.config;

import com.epam_final_project.common.security.JwtAuthenticationFilter;
import com.epam_final_project.trainerworkload.support.WithMongoContainer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.SecurityFilterChain;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The workload service runs exactly one security chain, its own: the shared auto-configuration's chain and JWT
 * filter back off because the service defines differently named beans of those types. Same context configuration
 * as WorkloadApiSecurityTest, so the context is shared.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "app.jwt.secret=test-secret-key-for-testing-purposes-only-32-chars-min",
        "app.jwt.service-password=unused"
})
@WithMongoContainer
class WorkloadSecurityWiringTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private FilterChainProxy filterChainProxy;

    @Test
    void exactlyOneChain_theWorkloadOne_matchingEveryRequest() {
        assertEquals(Set.of("workloadSecurityFilterChain"), context.getBeansOfType(SecurityFilterChain.class).keySet());
        assertEquals(1, filterChainProxy.getFilterChains().size());
        assertFalse(context.containsBean("jwtSecurityFilterChain"));
    }

    @Test
    void serviceTokenFilter_isTheOnlyJwtFilter_onceInTheChain_andNotAServletFilter() {
        assertEquals(Set.of("workloadJwtAuthenticationFilter"),
                context.getBeansOfType(JwtAuthenticationFilter.class).keySet());
        assertFalse(context.containsBean("jwtAuthenticationFilter"));

        var filters = filterChainProxy.getFilterChains().get(0).getFilters();
        assertEquals(1, filters.stream().filter(JwtAuthenticationFilter.class::isInstance).count());
        assertTrue(filters.stream().anyMatch(WorkloadJwtAuthenticationFilter.class::isInstance));

        FilterRegistrationBean<?> registration =
                context.getBean("jwtAuthenticationFilterRegistration", FilterRegistrationBean.class);
        assertSame(context.getBean(WorkloadJwtAuthenticationFilter.class), registration.getFilter());
        assertFalse(registration.isEnabled());
    }
}
