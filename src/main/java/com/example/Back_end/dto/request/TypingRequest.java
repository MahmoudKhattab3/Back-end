package com.example.Back_end.dto.request;

import java.util.UUID;

public record TypingRequest(UUID chatId, boolean typing) {
}
