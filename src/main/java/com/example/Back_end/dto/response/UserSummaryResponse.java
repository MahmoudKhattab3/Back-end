package com.example.Back_end.dto.response;
import java.util.UUID;
public record UserSummaryResponse(UUID id, String name, String profileImageUrl, boolean alreadyContact) { }
