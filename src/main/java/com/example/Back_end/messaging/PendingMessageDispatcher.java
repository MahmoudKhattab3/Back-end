package com.example.Back_end.messaging;

import com.example.Back_end.dto.response.PendingMessageResponse;
import com.example.Back_end.repository.MessageReceiptRepository;
import com.example.Back_end.service.PendingMessageService;
import com.example.Back_end.service.UnreadCounterService;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
public class PendingMessageDispatcher {
    private static final Logger log = LoggerFactory.getLogger(PendingMessageDispatcher.class);
    private final PendingMessageService pendingMessages;
    private final MessageReceiptRepository receipts;
    private final UnreadCounterService unread;
    private final SimpMessagingTemplate messaging;
    private final int batchSize;

    public PendingMessageDispatcher(
            PendingMessageService pendingMessages,
            MessageReceiptRepository receipts,
            UnreadCounterService unread,
            SimpMessagingTemplate messaging,
            @Value("${app.messaging.pending-batch-size:100}") int batchSize) {
        this.pendingMessages = pendingMessages;
        this.receipts = receipts;
        this.unread = unread;
        this.messaging = messaging;
        this.batchSize = Math.max(1, Math.min(batchSize, 100));
    }

    @Async("messageTaskExecutor")
    public void dispatch(UUID recipientId) {
        if (recipientId == null) {
            return;
        }
        receipts.resetPendingAttempts(recipientId);
        unread.rebuild(recipientId);
        UUID afterId = null;
        int sent = 0;
        while (true) {
            List<PendingMessageResponse> batch = pendingMessages.loadPending(recipientId, afterId, batchSize);
            if (batch.isEmpty()) {
                break;
            }
            for (PendingMessageResponse pending : batch) {
                messaging.convertAndSendToUser(recipientId.toString(), "/queue/messages", pending);
                afterId = pending.id();
                sent++;
            }
            if (batch.size() < batchSize) {
                break;
            }
        }
        log.info("pending messages dispatched userId={} count={}", recipientId, sent);
    }
}
