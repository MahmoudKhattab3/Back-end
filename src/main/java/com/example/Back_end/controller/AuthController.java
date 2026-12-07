package com.example.Back_end.controller;

import com.example.Back_end.dto.request.LoginRequest;
import com.example.Back_end.dto.request.LogoutRequest;
import com.example.Back_end.dto.request.RefreshTokenRequest;
import com.example.Back_end.dto.request.RegisterRequest;
import com.example.Back_end.dto.response.AuthResponse;
import com.example.Back_end.dto.response.UserResponse;
import com.example.Back_end.service.AuthService;
import com.example.Back_end.service.RateLimiter;
import com.example.Back_end.exception.RateLimitedException;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/v1/auth")
@Validated
public class AuthController {
    private final AuthService authService;
    private final RateLimiter rateLimiter;

    public AuthController(AuthService authService, RateLimiter rateLimiter) {
        this.authService = authService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping(value = "/register", consumes = "multipart/form-data")
    public ResponseEntity<UserResponse> register(@Valid @ModelAttribute RegisterRequest request) {
        UserResponse user = authService.register(request);
        return ResponseEntity.created(URI.create("/api/v1/users/" + user.id())).body(user);
    }

    @PostMapping(value = "/login", consumes = "application/json")
    public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        if (!rateLimiter.allowLogin(httpRequest.getRemoteAddr())) {
            throw new RateLimitedException();
        }
        return authService.login(request);
    }

    @PostMapping(value = "/refresh", consumes = "application/json")
    public AuthResponse refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return authService.refresh(request);
    }

    @PostMapping(value = "/logout", consumes = "application/json")
    public ResponseEntity<Void> logout(@Valid @RequestBody LogoutRequest request) {
        authService.logout(request);
        return ResponseEntity.noContent().build();
    }
}
