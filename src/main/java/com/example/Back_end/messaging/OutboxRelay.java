package com.example.Back_end.messaging;

import com.example.Back_end.entity.OutboxEvent;
import com.example.Back_end.enums.OutboxStatus;
import com.example.Back_end.repository.OutboxEventRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private final OutboxEventRepository outbox;
    private final DeliveryEventPublisher publisher;
    private final int batchSize;
    private final int maxAttempts;

    public OutboxRelay(
            OutboxEventRepository outbox,
            DeliveryEventPublisher publisher,
            @Value("${app.outbox.batch-size:100}") int batchSize,
            @Value("${app.outbox.max-attempts:10}") int maxAttempts) {
        this.outbox = outbox;
        this.publisher = publisher;
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:1000}")
    @Transactional
    public void relay() {
        OffsetDateTime now = now();
        List<OutboxEvent> batch = outbox.lockNextNewBatch(now, batchSize);
        int published = 0;
        for (OutboxEvent event : batch) {
            event.setPublishAttempts(event.getPublishAttempts() + 1);
            try {
                publisher.publishOutboxEvent(event);
                event.setStatus(OutboxStatus.PUBLISHED);
                event.setPublishedAt(now());
                event.setNextAttemptAt(null);
                published++;
                log.debug("outbox event published id={} aggregateId={} type={}",
                        event.getId(), event.getAggregateId(), event.getEventType());
            } catch (RuntimeException failure) {
                if (event.getPublishAttempts() >= maxAttempts) {
                    event.setStatus(OutboxStatus.FAILED);
                    log.error("outbox event exhausted retries id={} aggregateId={} type={}",
                            event.getId(), event.getAggregateId(), event.getEventType());
                } else {
                    long delaySeconds = Math.min(60, 1L << Math.min(event.getPublishAttempts() - 1, 6));
                    event.setNextAttemptAt(now().plusSeconds(delaySeconds));
                    log.warn("outbox publish failed id={} aggregateId={} attempt={}",
                            event.getId(), event.getAggregateId(), event.getPublishAttempts());
                }
            }
        }
        if (!batch.isEmpty()) {
            log.info("outbox relay batch processed count={} published={}", batch.size(), published);
        }
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
