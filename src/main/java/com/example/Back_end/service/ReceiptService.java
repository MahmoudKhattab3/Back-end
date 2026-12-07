package com.example.Back_end.service;

import java.util.UUID;
import java.time.OffsetDateTime;

public interface ReceiptService {
    boolean markDelivered(UUID messageId, UUID recipientId);

    boolean markRead(UUID messageId, UUID recipientId);

    boolean markExpired(UUID messageId);

    int markReadThrough(UUID chatId, UUID upToMessageId, UUID recipientId);

    int expireBatch(OffsetDateTime now, int batchSize, String expiredContentPolicy);
}
