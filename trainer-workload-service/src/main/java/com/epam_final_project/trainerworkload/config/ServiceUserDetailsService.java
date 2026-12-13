package com.epam_final_project.trainerworkload.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class ServiceUserDetailsService implements UserDetailsService {

    @Value("${app.jwt.service-username}")
    private String serviceUsername;

    @Value("${app.jwt.service-password}")
    private String servicePassword;

    private final PasswordEncoder passwordEncoder;
    private String encodedServicePassword;

    public ServiceUserDetailsService(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    @PostConstruct
    public void init() {
        this.encodedServicePassword = passwordEncoder.encode(servicePassword);
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        if (serviceUsername.equals(username)) {
            return User.withUsername(username)
                    .password(encodedServicePassword)
                    .authorities("ROLE_SERVICE")
                    .build();
        }
        throw new UsernameNotFoundException("Service not found: " + username);
    }
}