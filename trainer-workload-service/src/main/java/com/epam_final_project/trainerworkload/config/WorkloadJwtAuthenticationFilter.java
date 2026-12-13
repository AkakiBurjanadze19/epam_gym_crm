package com.epam_final_project.trainerworkload.config;

import com.epam_final_project.common.security.JwtAuthenticationFilter;
import com.epam_final_project.common.security.JwtService;
import org.springframework.security.core.userdetails.UserDetailsService;

/** Accepts only service tokens whose audience is this service (see {@link JwtService#generateServiceToken}). */
public class WorkloadJwtAuthenticationFilter extends JwtAuthenticationFilter {

    public WorkloadJwtAuthenticationFilter(JwtService jwtService, UserDetailsService userDetailsService,
                                           String serviceAudience) {
        super(jwtService, userDetailsService, serviceAudience);
    }
}
