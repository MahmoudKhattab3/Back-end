package com.example.Back_end.messaging;

import java.util.UUID;

/** Identifier-only event sent over RabbitMQ; message content stays in PostgreSQL. */
public record DeliveryPushEvent(UUID messageId, UUID recipientId, UUID chatId, int attempt) {
}
