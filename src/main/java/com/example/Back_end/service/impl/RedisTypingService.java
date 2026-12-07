package com.example.Back_end.service.impl;

import com.example.Back_end.presence.RedisCircuitBreaker;
import com.example.Back_end.service.TypingService;
import java.time.Duration;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
@Primary
@ConditionalOnProperty(prefix = "app.redis", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RedisTypingService implements TypingService {
    private final StringRedisTemplate redis;
    private final RedisCircuitBreaker circuit;
    private final LocalTypingService local;

    public RedisTypingService(StringRedisTemplate redis, RedisCircuitBreaker circuit, LocalTypingService local) {
        this.redis = redis;
        this.circuit = circuit;
        this.local = local;
    }

    @Override
    public void setTyping(UUID chatId, UUID userId, boolean typing) {
        circuit.execute("typing-update", () -> {
            String key = key(chatId, userId);
            if (typing) {
                redis.opsForValue().set(key, "1", Duration.ofSeconds(5));
            } else {
                redis.delete(key);
            }
            return true;
        }, () -> {
            local.setTyping(chatId, userId, typing);
            return false;
        });
    }

    @Override
    public boolean isTyping(UUID chatId, UUID userId) {
        return circuit.execute("typing-lookup", () -> "1".equals(redis.opsForValue().get(key(chatId, userId))),
                () -> local.isTyping(chatId, userId));
    }

    private String key(UUID chatId, UUID userId) {
        return "chat:typing:" + chatId + ":" + userId;
    }
}
