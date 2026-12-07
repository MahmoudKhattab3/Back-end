package com.example.Back_end.scheduler;

import com.example.Back_end.entity.MessageReceipt;
import com.example.Back_end.messaging.DeliveryEventPublisher;
import com.example.Back_end.messaging.DeliveryPushEvent;
import com.example.Back_end.presence.PresenceService;
import com.example.Back_end.repository.MessageReceiptRepository;
import com.example.Back_end.service.DistributedLock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class RetryScheduler {
    private static final Logger log = LoggerFactory.getLogger(RetryScheduler.class);
    private final DistributedLock locks;
    private final MessageReceiptRepository receipts;
    private final PresenceService presence;
    private final DeliveryEventPublisher publisher;
    private final ObjectMapper mapper;
    private final int maxAttempts;
    private final int batchSize;
    private final long ackTimeoutSeconds;

    public RetryScheduler(
            DistributedLock locks,
            MessageReceiptRepository receipts,
            PresenceService presence,
            DeliveryEventPublisher publisher,
            ObjectMapper mapper,
            @Value("${app.messaging.max-delivery-attempts:5}") int maxAttempts,
            @Value("${app.messaging.retry-batch-size:20}") int batchSize,
            @Value("${app.messaging.ack-timeout-seconds:30}") long ackTimeoutSeconds) {
        this.locks = locks;
        this.receipts = receipts;
        this.presence = presence;
        this.publisher = publisher;
        this.mapper = mapper;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.batchSize = Math.max(1, Math.min(batchSize, 30));
        this.ackTimeoutSeconds = Math.max(1, ackTimeoutSeconds);
    }

    @Scheduled(fixedDelayString = "${app.messaging.retry-interval-ms:15000}")
    public void retryOnlinePending() {
        var lease = locks.tryAcquire("retry-scheduler", Duration.ofMinutes(3));
        if (lease.isEmpty()) {
            return;
        }
        try (DistributedLock.Lease ignored = lease.get()) {
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
            List<MessageReceipt> candidates = receipts.findRetryCandidates(maxAttempts, now,
                    PageRequest.of(0, batchSize));
            if (candidates.isEmpty()) {
                return;
            }
            Set<java.util.UUID> onlineUserIds = presence.getOnlineUserIds(candidates.stream()
                    .map(receipt -> receipt.getId().getUserId()).distinct().toList());
            int scheduled = 0;
            for (MessageReceipt receipt : candidates) {
                if (!retryIsDue(receipt, now)) {
                    continue;
                }
                java.util.UUID recipientId = receipt.getId().getUserId();
                var owners = presence.lookupInstances(recipientId);
                if (owners.isPresent() && owners.get().isEmpty()) {
                    continue;
                }
                DeliveryPushEvent event = new DeliveryPushEvent(receipt.getId().getMessageId(), recipientId,
                        receipt.getMessage().getConversation().getId(), receipt.getDeliveryAttempts());
                String payload = mapper.writeValueAsString(event);
                if (owners.isEmpty()) {
                    publisher.publishFanoutPush(payload);
                } else {
                    for (String instanceId : owners.get()) {
                        publisher.publishTargetedPush(instanceId, payload);
                    }
                }
                receipts.markRetryScheduled(receipt.getId().getMessageId(), recipientId, now);
                scheduled++;
            }
            if (scheduled > 0) {
                log.info("pending message retries scheduled count={} onlineUsers={}", scheduled, onlineUserIds.size());
            }
        } catch (Exception failure) {
            log.warn("pending retry run failed exception={}", failure.getClass().getSimpleName());
        }
    }

    private boolean retryIsDue(MessageReceipt receipt, OffsetDateTime now) {
        OffsetDateTime baseAt = receipt.getLastAttemptAt() == null
                ? receipt.getMessage().getSentAt()
                : receipt.getLastAttemptAt();
        long multiplier = 1L << Math.min(receipt.getDeliveryAttempts(), 6);
        long delaySeconds = Math.min(TimeUnit.MINUTES.toSeconds(5), ackTimeoutSeconds * multiplier);
        return !baseAt.plusSeconds(delaySeconds).isAfter(now);
    }
}
