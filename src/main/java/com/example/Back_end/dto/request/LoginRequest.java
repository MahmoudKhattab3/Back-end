package com.example.Back_end.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record LoginRequest(
        @NotBlank String identifier,
        @NotBlank String password,
        UUID deviceId,
        @Size(max = 100) String deviceName,
        @Size(max = 30) String platform,
        @Size(max = 2048) String pushToken) {
    public LoginRequest(String identifier, String password) {
        this(identifier, password, null, null, null, null);
    }
}
