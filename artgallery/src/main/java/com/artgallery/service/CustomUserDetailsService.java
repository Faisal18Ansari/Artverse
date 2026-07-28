package com.artgallery.service;

import com.artgallery.model.User;
import com.artgallery.repository.UserRepository;
import org.springframework.security.core.userdetails.*;
import org.springframework.stereotype.Service;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository repo;

    public CustomUserDetailsService(UserRepository repo) {
        this.repo = repo;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = repo.findByUsername(username)
                .orElseGet(() -> repo.findByEmail(username)
                        .orElseThrow(() -> new UsernameNotFoundException("User not found")));

        if (Boolean.TRUE.equals(user.getIsBot())) {
            throw new UsernameNotFoundException("Account not available for login");
        }

        // FIX 1.3: was hardcoded .roles("USER") for every account regardless
        // of actual privilege level. Now reads the real role column, with a
        // null-safe fallback to "USER" for any row that somehow has a null
        String role = (user.getRole() == null || user.getRole().isBlank()) ? "USER" : user.getRole();

        return org.springframework.security.core.userdetails.User
                .withUsername(user.getUsername())
                .password(user.getPassword())
                .roles(role)
                .build();
    }
}