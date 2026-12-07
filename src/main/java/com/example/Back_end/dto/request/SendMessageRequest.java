package com.example.Back_end.dto.request;

import com.example.Back_end.enums.MessageType;
import java.util.UUID;

public record SendMessageRequest(UUID clientMessageId, UUID chatId, MessageType type, String content) {
}
