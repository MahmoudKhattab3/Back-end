package com.example.Back_end.service.impl;

import com.example.Back_end.entity.User;
import com.example.Back_end.exception.ResourceNotFoundException;
import com.example.Back_end.repository.UserRepository;
import com.example.Back_end.service.CurrentUserService;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
public class CurrentUserServiceImpl implements CurrentUserService {
    private final UserRepository users;

    public CurrentUserServiceImpl(UserRepository users) {
        this.users = users;
    }

    public User getCurrentUser() {
        var a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !a.isAuthenticated() || "anonymousUser".equals(a.getName()))
            throw new org.springframework.security.access.AccessDeniedException("Authentication is required");
        return users.findByEmail(a.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user was not found"));
    }
}
