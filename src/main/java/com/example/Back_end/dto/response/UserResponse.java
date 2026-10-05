package com.example.Back_end.dto.response;

import java.time.OffsetDateTime;
import java.util.UUID;

public record UserResponse(UUID id, String name, String email, String phone, String profileImageUrl,
        OffsetDateTime createdAt) {
}
