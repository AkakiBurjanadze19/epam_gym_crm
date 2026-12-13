package com.epam_final_project.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Authenticates requests carrying {@code Authorization: Bearer <jwt>}.
 * <ul>
 *   <li>Refresh tokens are never accepted here (they are only valid at the refresh endpoint).</li>
 *   <li>Without a service audience (main app) only user access tokens are accepted; with one
 *       (workload service) only service tokens whose {@code aud} names that audience.</li>
 *   <li>An optional {@link AccessTokenRevocationChecker} can reject tokens revoked before expiry.</li>
 * </ul>
 * A token that fails any check leaves the request unauthenticated, so protected endpoints answer 401.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final String serviceAudience;
    private final AccessTokenRevocationChecker revocationChecker;

    /** User access tokens only. */
    public JwtAuthenticationFilter(JwtService jwtService, UserDetailsService userDetailsService) {
        this(jwtService, userDetailsService, (AccessTokenRevocationChecker) null);
    }

    /** User access tokens only, minus those the (optional) checker reports as revoked. */
    public JwtAuthenticationFilter(JwtService jwtService, UserDetailsService userDetailsService,
                                   AccessTokenRevocationChecker revocationChecker) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
        this.serviceAudience = null;
        this.revocationChecker = revocationChecker;
    }

    /** Service tokens addressed to {@code serviceAudience} only. */
    public JwtAuthenticationFilter(JwtService jwtService, UserDetailsService userDetailsService, String serviceAudience) {
        if (serviceAudience == null || serviceAudience.isBlank()) {
            throw new IllegalArgumentException("serviceAudience must not be blank");
        }
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
        this.serviceAudience = serviceAudience;
        this.revocationChecker = null;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            authenticate(authHeader.substring(7), request);
        }
        filterChain.doFilter(request, response);
    }

    private void authenticate(String token, HttpServletRequest request) {
        String username;
        try {
            username = jwtService.extractUsername(token);
        } catch (Exception e) {
            return; // malformed, forged or expired
        }
        if (username == null || jwtService.isRefreshToken(token)) {
            return;
        }
        if (!isAcceptedTokenType(token)) {
            return;
        }
        if (revocationChecker != null && revocationChecker.isRevoked(
                jwtService.extractTokenId(token), username, jwtService.extractIssuedAt(token))) {
            return;
        }

        UserDetails userDetails;
        try {
            userDetails = userDetailsService.loadUserByUsername(username);
        } catch (UsernameNotFoundException e) {
            return; // e.g. the account was deleted after the token was issued
        }

        if (jwtService.isTokenValid(token, userDetails)) {
            UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                    userDetails,
                    null,
                    userDetails.getAuthorities()
            );
            authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authToken);
        }
    }

    /** Main app: user tokens only. Workload service: service tokens for its own audience only. */
    private boolean isAcceptedTokenType(String token) {
        return serviceAudience == null
                ? !jwtService.isServiceToken(token)
                : jwtService.isServiceTokenFor(token, serviceAudience);
    }
}
