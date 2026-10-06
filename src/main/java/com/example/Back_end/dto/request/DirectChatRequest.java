package com.example.Back_end.dto.request;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
public record DirectChatRequest(@NotNull UUID contactUserId) { }
