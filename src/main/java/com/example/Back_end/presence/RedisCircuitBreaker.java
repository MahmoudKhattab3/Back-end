package com.example.Back_end.presence;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RedisCircuitBreaker {
    private static final Logger log = LoggerFactory.getLogger(RedisCircuitBreaker.class);
    private final int failureThreshold;
    private final Duration openDuration;
    private final AtomicInteger failures = new AtomicInteger();
    private final AtomicLong fallbackCount = new AtomicLong();
    private volatile Instant openUntil = Instant.MIN;

    public RedisCircuitBreaker(
            @Value("${app.redis.failure-threshold:3}") int failureThreshold,
            @Value("${app.redis.circuit-open-seconds:30}") long openSeconds) {
        this.failureThreshold = Math.max(1, failureThreshold);
        this.openDuration = Duration.ofSeconds(Math.max(1, openSeconds));
    }

    public <T> T execute(String operation, Supplier<T> redisCall, Supplier<T> fallback) {
        if (Instant.now().isBefore(openUntil)) {
            fallbackCount.incrementAndGet();
            return fallback.get();
        }
        try {
            T result = redisCall.get();
            failures.set(0);
            return result;
        } catch (RuntimeException exception) {
            fallbackCount.incrementAndGet();
            if (failures.incrementAndGet() >= failureThreshold) {
                openUntil = Instant.now().plus(openDuration);
                failures.set(0);
            }
            log.warn("Redis fallback activated operation={} exception={}",
                    operation, exception.getClass().getSimpleName());
            return fallback.get();
        }
    }

    public boolean isOpen() {
        return Instant.now().isBefore(openUntil);
    }

    public long fallbackCount() {
        return fallbackCount.get();
    }
}
