package com.epam_final_project.common.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Shared JWT security for the Gym CRM services (registered in
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}).
 *
 * <p>As an auto-configuration it is processed after the application's own configuration, so every
 * {@code @ConditionalOnMissingBean} here sees the beans a service defines itself: a service that declares its own
 * {@link SecurityFilterChain} or {@link JwtAuthenticationFilter} (the workload service) replaces the defaults
 * below, whatever the order of its configuration classes. It must run before Spring Boot's security
 * auto-configurations, whose default chains would otherwise be registered first and switch this one off.
 *
 * <p>Services must not component-scan or {@code @Import} this class. ({@code @SpringBootApplication}'s scan skips
 * classes listed as auto-configurations, so the main app's scan of {@code com.epam_final_project} is fine.)
 */
@AutoConfiguration(before = SecurityAutoConfiguration.class,
        beforeName = "org.springframework.boot.actuate.autoconfigure.security.servlet.ManagementWebSecurityAutoConfiguration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableWebSecurity
@EnableMethodSecurity
public class CommonSecurityAutoConfiguration {

    /** Public in every service: health/info/Prometheus probes and springdoc's default Swagger UI and spec paths. */
    public static final String[] COMMON_PUBLIC_PATHS = {
            "/actuator/health/**", "/actuator/info", "/actuator/prometheus",
            "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**"
    };

    @Bean
    @ConditionalOnMissingBean
    public JwtService jwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration}") long expirationMs,
            @Value("${app.jwt.refresh-expiration:604800000}") long refreshExpirationMs,
            @Value("${app.jwt.service-token-expiration:" + JwtService.DEFAULT_SERVICE_TOKEN_EXPIRATION_MS + "}")
            long serviceTokenExpirationMs) {
        return new JwtService(secret, expirationMs, refreshExpirationMs, serviceTokenExpirationMs);
    }

    /** User access tokens only (minus revoked ones, if the service provides an {@link AccessTokenRevocationChecker}). */
    @Bean
    @ConditionalOnMissingBean(JwtAuthenticationFilter.class)
    public JwtAuthenticationFilter jwtAuthenticationFilter(JwtService jwtService, UserDetailsService userDetailsService,
                                                           ObjectProvider<AccessTokenRevocationChecker> revocationChecker) {
        return new JwtAuthenticationFilter(jwtService, userDetailsService, revocationChecker.getIfAvailable());
    }

    /**
     * The JWT filter is a {@code Filter} bean, so Spring Boot would also register it with the servlet container and
     * run it outside the security chain, on every request. It belongs only in the chain. Applies to whichever
     * {@link JwtAuthenticationFilter} bean the service ends up with (this one or its own).
     */
    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> jwtAuthenticationFilterRegistration(JwtAuthenticationFilter filter) {
        FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /**
     * Stateless chain for user access tokens: {@link #COMMON_PUBLIC_PATHS} and the service's {@link PublicPaths} are
     * open, everything else needs a valid token (401 otherwise).
     */
    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    public SecurityFilterChain jwtSecurityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter,
                                                      CorsConfigurationSource corsConfigurationSource,
                                                      ObjectProvider<PublicPaths> publicPaths) throws Exception {
        String[] servicePublicPaths = publicPaths.orderedStream()
                .flatMap(paths -> paths.patterns().stream())
                .toArray(String[]::new);
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(COMMON_PUBLIC_PATHS).permitAll();
                    if (servicePublicPaths.length > 0) {
                        auth.requestMatchers(servicePublicPaths).permitAll();
                    }
                    auth.anyRequest().authenticated();
                })
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) ->
                                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized"))
                );
        return http.build();
    }

    @Bean
    @ConditionalOnMissingBean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of("http://localhost:3000", "http://localhost:8080", "http://localhost:8081"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    @ConditionalOnMissingBean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
