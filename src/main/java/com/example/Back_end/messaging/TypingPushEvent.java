package com.example.Back_end.messaging;

import java.util.UUID;

public record TypingPushEvent(String eventType, UUID chatId, UUID recipientId, UUID senderId, boolean typing) {
}
