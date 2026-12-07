package com.example.Back_end.dto.response;

import com.example.Back_end.enums.AckType;
import java.time.OffsetDateTime;
import java.util.UUID;

public record ServerAckResponse(
        AckType ackType,
        UUID messageId,
        UUID clientMessageId,
        UUID chatId,
        OffsetDateTime createdAt) {
}
