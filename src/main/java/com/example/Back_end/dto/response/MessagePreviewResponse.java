package com.example.Back_end.dto.response;
import java.time.OffsetDateTime;
import java.util.UUID;
public record MessagePreviewResponse(String text, OffsetDateTime sentAt, UUID senderId) { }
