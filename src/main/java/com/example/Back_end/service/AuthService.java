package com.example.Back_end.service;

import com.example.Back_end.dto.request.LoginRequest;
import com.example.Back_end.dto.request.LogoutRequest;
import com.example.Back_end.dto.request.RefreshTokenRequest;
import com.example.Back_end.dto.request.RegisterRequest;
import com.example.Back_end.dto.response.AuthResponse;
import com.example.Back_end.dto.response.UserResponse;

public interface AuthService {
    UserResponse register(RegisterRequest request);

    AuthResponse login(LoginRequest request);

    AuthResponse refresh(RefreshTokenRequest request);

    void logout(LogoutRequest request);
}
