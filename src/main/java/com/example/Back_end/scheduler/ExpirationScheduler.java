package com.example.Back_end.scheduler;

import com.example.Back_end.service.DistributedLock;
import com.example.Back_end.service.ReceiptService;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ExpirationScheduler {
    private static final Logger log = LoggerFactory.getLogger(ExpirationScheduler.class);
    private final DistributedLock locks;
    private final ReceiptService receipts;
    private final int batchSize;
    private final String policy;

    public ExpirationScheduler(
            DistributedLock locks,
            ReceiptService receipts,
            @Value("${app.messaging.expiration-batch-size:200}") int batchSize,
            @Value("${app.messaging.expired-content-policy:NULLIFY}") String policy) {
        this.locks = locks;
        this.receipts = receipts;
        this.batchSize = Math.max(1, Math.min(batchSize, 500));
        this.policy = policy;
    }

    @Scheduled(cron = "${app.messaging.expiration-cron:0 0 * * * *}")
    public void expire() {
        var lease = locks.tryAcquire("expiration", Duration.ofMinutes(2));
        if (lease.isEmpty()) {
            return;
        }
        try (DistributedLock.Lease ignored = lease.get()) {
            int total = 0;
            for (int batch = 0; batch < 20; batch++) {
                int affected = receipts.expireBatch(OffsetDateTime.now(ZoneOffset.UTC), batchSize, policy);
                total += affected;
                if (affected < batchSize) {
                    break;
                }
            }
            if (total > 0) {
                log.info("message expiration completed policy={} messages={}", policy, total);
            }
        }
    }
}
