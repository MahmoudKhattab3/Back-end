package com.example.Back_end.dto.response;

import java.time.OffsetDateTime;
import java.util.UUID;

public record PendingMessageResponse(
        UUID id,
        UUID chatId,
        UUID senderId,
        String contentType,
        String body,
        OffsetDateTime sentAt) {
}
