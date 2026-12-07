package com.example.Back_end.messaging;

import java.util.UUID;

public record MessageCreatedEvent(UUID messageId, UUID chatId) {
}
