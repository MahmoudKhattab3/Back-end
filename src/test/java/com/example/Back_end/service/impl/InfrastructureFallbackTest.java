package com.example.Back_end.service.impl;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.Back_end.presence.RedisCircuitBreaker;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class InfrastructureFallbackTest {
    @Test
    void localRateLimiterEnforcesWindowLimit() {
        LocalRateLimiter limiter = new LocalRateLimiter(1, 1, 1);
        UUID userId = UUID.randomUUID();
        assertTrue(limiter.allowSend(userId));
        assertFalse(limiter.allowSend(userId));
    }

    @Test
    void lockCannotBeReleasedByAnOldOwner() {
        LocalDistributedLock locks = new LocalDistributedLock();
        var first = locks.tryAcquire("job", Duration.ofSeconds(10)).orElseThrow();
        assertTrue(locks.tryAcquire("job", Duration.ofSeconds(10)).isEmpty());
        first.close();
        var second = locks.tryAcquire("job", Duration.ofSeconds(10)).orElseThrow();
        first.close();
        assertTrue(locks.tryAcquire("job", Duration.ofSeconds(10)).isEmpty());
        second.close();
        assertTrue(locks.tryAcquire("job", Duration.ofSeconds(10)).isPresent());
    }

    @Test
    void redisCircuitFallsBackAndOpensAfterConfiguredFailures() {
        RedisCircuitBreaker breaker = new RedisCircuitBreaker(1, 30);
        assertEqualsFallback(breaker.execute("test", () -> { throw new IllegalStateException(); }, () -> "local"));
        assertEqualsFallback(breaker.execute("test", () -> "redis", () -> "local"));
        org.junit.jupiter.api.Assertions.assertEquals(2, breaker.fallbackCount());
    }

    @Test
    void localTypingStateCanBeClearedImmediately() {
        LocalTypingService typing = new LocalTypingService();
        UUID chatId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        typing.setTyping(chatId, userId, true);
        assertTrue(typing.isTyping(chatId, userId));
        typing.setTyping(chatId, userId, false);
        assertFalse(typing.isTyping(chatId, userId));
    }

    private void assertEqualsFallback(String value) {
        org.junit.jupiter.api.Assertions.assertEquals("local", value);
    }
}
