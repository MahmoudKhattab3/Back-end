package com.example.Back_end.service;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.scheduling.annotation.Async;

@Component
public class UnreadCounterEventListener {
    public record ReceiptCreated(UUID userId, UUID chatId) {}

    private final UnreadCounterService unread;

    public UnreadCounterEventListener(UnreadCounterService unread) {
        this.unread = unread;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Async("messageTaskExecutor")
    public void receiptCreated(ReceiptCreated event) {
        unread.increment(event.userId(), event.chatId());
    }
}
