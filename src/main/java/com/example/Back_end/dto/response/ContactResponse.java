package com.example.Back_end.dto.response;
import java.time.OffsetDateTime;
import java.util.UUID;
public record ContactResponse(UUID id, UserSummaryResponse user, String nickname, OffsetDateTime createdAt) { }
