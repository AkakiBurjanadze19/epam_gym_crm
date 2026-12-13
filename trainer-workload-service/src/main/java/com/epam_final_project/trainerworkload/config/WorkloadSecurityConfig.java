package com.epam_final_project.trainerworkload.config;

import com.epam_final_project.common.security.CommonSecurityAutoConfiguration;
import com.epam_final_project.common.security.JwtService;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.util.Arrays;

/**
 * The workload service's only security chain, for every request:
 * <ul>
 *   <li>{@code /api/trainer-workload/**}: service token for this service ({@code ROLE_SERVICE}), checked here,
 *       before Spring MVC reads or validates the request (the controller's {@code @PreAuthorize} stays as a
 *       second line);</li>
 *   <li>public: actuator health/info/prometheus and Swagger UI / OpenAPI spec
 *       ({@link CommonSecurityAutoConfiguration#COMMON_PUBLIC_PATHS}), plus the H2 console when it is enabled
 *       (plain local run only);</li>
 *   <li>everything else is denied: 401 without a service token, 403 with one.</li>
 * </ul>
 * Rejections are JSON ({@link WorkloadSecurityErrorHandler}). The bean names differ from the shared
 * auto-configuration's ({@code jwtAuthenticationFilter}, {@code jwtSecurityFilterChain}), which backs off because
 * these beans exist.
 */
@Configuration
public class WorkloadSecurityConfig {

    static final String API_PATHS = "/api/trainer-workload/**";

    /** Service tokens must be addressed to this service ({@code aud} = spring.application.name). */
    @Bean
    public WorkloadJwtAuthenticationFilter workloadJwtAuthenticationFilter(JwtService jwtService,
                                                                           UserDetailsService userDetailsService,
                                                                           @Value("${spring.application.name}") String serviceName) {
        return new WorkloadJwtAuthenticationFilter(jwtService, userDetailsService, serviceName);
    }

    @Bean
    public SecurityFilterChain workloadSecurityFilterChain(HttpSecurity http,
                                                           WorkloadJwtAuthenticationFilter workloadJwtAuthenticationFilter,
                                                           WorkloadSecurityErrorHandler errorHandler,
                                                           @Value("${spring.h2.console.enabled:false}") boolean h2ConsoleEnabled,
                                                           @Value("${spring.h2.console.path:/h2-console}") String h2ConsolePath)
            throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> {
                    // Error dispatches keep the status of the original request instead of turning into 401/403
                    auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    auth.requestMatchers(ant(API_PATHS)).hasRole("SERVICE");
                    auth.requestMatchers(ant(CommonSecurityAutoConfiguration.COMMON_PUBLIC_PATHS)).permitAll();
                    if (h2ConsoleEnabled) {
                        auth.requestMatchers(ant(h2ConsolePath + "/**")).permitAll();
                    }
                    auth.anyRequest().denyAll();
                })
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler))
                .addFilterBefore(workloadJwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        if (h2ConsoleEnabled) {
            // the console is a frameset served from this origin
            http.headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));
        }
        return http.build();
    }

    /**
     * Plain path matchers. {@code requestMatchers(String...)} refuses to guess between Spring MVC and servlet paths
     * once a second servlet (the H2 console) is registered.
     */
    private static RequestMatcher[] ant(String... patterns) {
        return Arrays.stream(patterns).map(AntPathRequestMatcher::antMatcher).toArray(RequestMatcher[]::new);
    }
}
