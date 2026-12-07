package com.example.Back_end.dto.response;

import com.example.Back_end.enums.AckType;
import java.util.List;
import java.util.UUID;

public record ReceiptAckResponse(AckType ackType, UUID chatId, UUID upToMessageId, List<UUID> messageIds) {
}
