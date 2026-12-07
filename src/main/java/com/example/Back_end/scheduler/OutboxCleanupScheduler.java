package com.example.Back_end.scheduler;

import com.example.Back_end.repository.OutboxEventRepository;
import com.example.Back_end.service.DistributedLock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OutboxCleanupScheduler {
    private static final Logger log = LoggerFactory.getLogger(OutboxCleanupScheduler.class);
    private final DistributedLock locks;
    private final OutboxEventRepository outbox;
    private final int retainDays;
    private final int batchSize;

    public OutboxCleanupScheduler(
            DistributedLock locks,
            OutboxEventRepository outbox,
            @Value("${app.outbox.cleanup-days:7}") int retainDays,
            @Value("${app.outbox.cleanup-batch-size:500}") int batchSize) {
        this.locks = locks;
        this.outbox = outbox;
        this.retainDays = Math.max(1, retainDays);
        this.batchSize = Math.max(1, Math.min(batchSize, 2_000));
    }

    @Scheduled(cron = "${app.outbox.cleanup-cron:0 20 3 * * *}")
    public void cleanup() {
        var lease = locks.tryAcquire("outbox-cleanup", Duration.ofMinutes(2));
        if (lease.isEmpty()) {
            return;
        }
        try (DistributedLock.Lease ignored = lease.get()) {
            OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusDays(retainDays);
            int deleted = 0;
            for (int batch = 0; batch < 20; batch++) {
                int count = outbox.deletePublishedBefore(cutoff, batchSize);
                deleted += count;
                if (count < batchSize) {
                    break;
                }
            }
            if (deleted > 0) {
                log.info("published outbox events cleaned count={} retentionDays={}", deleted, retainDays);
            }
        }
    }
}
