package com.example.Back_end.service.impl;

import com.example.Back_end.service.RateLimiter;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class LocalRateLimiter implements RateLimiter {
    private record Window(long startsAt, int count) {}
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final int sendLimit;
    private final int typingLimit;
    private final int loginLimit;

    public LocalRateLimiter(
            @Value("${app.messaging.rate-limit-per-minute:60}") int sendLimit,
            @Value("${app.messaging.typing-rate-limit-per-minute:30}") int typingLimit,
            @Value("${app.auth.login-rate-limit-per-minute:10}") int loginLimit) {
        this.sendLimit = sendLimit;
        this.typingLimit = typingLimit;
        this.loginLimit = loginLimit;
    }

    @Override
    public boolean allowSend(UUID userId) {
        return allow("send:" + userId, sendLimit);
    }

    @Override
    public boolean allowTyping(UUID userId) {
        return allow("typing:" + userId, typingLimit);
    }

    @Override
    public boolean allowLogin(String remoteAddress) {
        return allow("login:" + (remoteAddress == null ? "unknown" : remoteAddress), loginLimit);
    }

    private boolean allow(String key, int limit) {
        long now = System.currentTimeMillis();
        windows.entrySet().removeIf(entry -> now - entry.getValue().startsAt() >= 60_000);
        Window result = windows.compute(key, (ignored, current) -> {
            if (current == null || now - current.startsAt() >= 60_000) {
                return new Window(now, 1);
            }
            return new Window(current.startsAt(), current.count() + 1);
        });
        return result.count() <= Math.max(1, limit);
    }
}
