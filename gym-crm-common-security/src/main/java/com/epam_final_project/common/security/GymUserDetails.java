package com.epam_final_project.common.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

public class GymUserDetails implements UserDetails {
    private final String username;
    private final String password;
    private final UserType userType;
    private final boolean isActive;

    public GymUserDetails(String username, String password, UserType userType, boolean isActive) {
        this.username = username;
        this.password = password;
        this.userType = userType;
        this.isActive = isActive;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + userType.name()));
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return isActive;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return isActive;
    }

    public UserType getUserType() {
        return userType;
    }

    public boolean isActive() {
        return isActive;
    }
}