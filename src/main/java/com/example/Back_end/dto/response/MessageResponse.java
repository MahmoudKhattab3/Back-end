package com.example.Back_end.dto.response;
import java.time.OffsetDateTime;
import java.util.UUID;
public record MessageResponse(UUID id, UUID senderId, String contentType, String body, OffsetDateTime sentAt) { }
