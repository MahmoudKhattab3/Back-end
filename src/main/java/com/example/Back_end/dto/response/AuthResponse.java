package com.example.Back_end.dto.response;

import java.util.UUID;

public record AuthResponse(String accessToken, String refreshToken, String tokenType, long expiresIn,
        long refreshExpiresIn, UUID deviceId, UserResponse user) {
}
