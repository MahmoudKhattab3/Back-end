package com.example.Back_end.config;

import com.example.Back_end.enums.MessageStatus;
import com.example.Back_end.enums.OutboxStatus;
import com.example.Back_end.presence.RedisCircuitBreaker;
import com.example.Back_end.repository.MessageReceiptRepository;
import com.example.Back_end.repository.OutboxEventRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class MessagingMetrics {
    public MessagingMetrics(
            MeterRegistry registry,
            OutboxEventRepository outbox,
            MessageReceiptRepository receipts,
            RedisCircuitBreaker redisCircuitBreaker) {
        Gauge.builder("chat.outbox.new", outbox, repository -> repository.countByStatus(OutboxStatus.NEW))
                .description("Unpublished PostgreSQL outbox events")
                .register(registry);
        Gauge.builder("chat.outbox.failed", outbox, repository -> repository.countByStatus(OutboxStatus.FAILED))
                .description("Outbox events exhausted after publish retries")
                .register(registry);
        Gauge.builder("chat.receipts.pending", receipts,
                        repository -> repository.countByStatus(MessageStatus.PENDING))
                .description("Messages waiting for recipient acknowledgement")
                .register(registry);
        Gauge.builder("chat.redis.fallbacks", redisCircuitBreaker, RedisCircuitBreaker::fallbackCount)
                .description("Redis operations served by in-memory fallback")
                .register(registry);
    }
}
