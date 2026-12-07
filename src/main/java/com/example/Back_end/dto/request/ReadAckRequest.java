package com.example.Back_end.dto.request;

import java.util.UUID;

public record ReadAckRequest(UUID chatId, UUID upToMessageId) {
}
