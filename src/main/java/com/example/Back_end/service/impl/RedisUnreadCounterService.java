package com.example.Back_end.service.impl;

import com.example.Back_end.presence.RedisCircuitBreaker;
import com.example.Back_end.repository.MessageReceiptRepository;
import com.example.Back_end.service.UnreadCounterService;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Primary
@ConditionalOnProperty(prefix = "app.redis", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RedisUnreadCounterService implements UnreadCounterService {
    private static final String KEY_PREFIX = "chat:unread:";
    private final StringRedisTemplate redis;
    private final RedisCircuitBreaker circuit;
    private final LocalUnreadCounterService local;
    private final MessageReceiptRepository receipts;
    private final long ttlSeconds;

    public RedisUnreadCounterService(
            StringRedisTemplate redis,
            RedisCircuitBreaker circuit,
            LocalUnreadCounterService local,
            MessageReceiptRepository receipts,
            @Value("${app.unread.ttl-seconds:86400}") long ttlSeconds) {
        this.redis = redis;
        this.circuit = circuit;
        this.local = local;
        this.receipts = receipts;
        this.ttlSeconds = Math.max(60, ttlSeconds);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void increment(UUID userId, UUID chatId) {
        circuit.execute("unread-increment", () -> {
            String key = key(userId);
            redis.opsForHash().increment(key, chatId.toString(), 1);
            redis.expire(key, java.time.Duration.ofSeconds(ttlSeconds));
            return true;
        }, () -> {
            local.increment(userId, chatId);
            return false;
        });
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public long get(UUID userId, UUID chatId) {
        return circuit.execute("unread-get", () -> {
            String key = key(userId);
            Object value = redis.opsForHash().get(key, chatId.toString());
            if (value == null && !Boolean.TRUE.equals(redis.hasKey(key))) {
                rebuildRedis(userId);
                value = redis.opsForHash().get(key, chatId.toString());
            }
            return value == null ? 0L : Long.parseLong(value.toString());
        }, () -> local.get(userId, chatId));
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Map<UUID, Long> getAll(UUID userId, java.util.Collection<UUID> chatIds) {
        if (chatIds == null || chatIds.isEmpty()) {
            return Map.of();
        }
        return circuit.execute("unread-batch-get", () -> {
            java.util.List<UUID> requested = java.util.List.copyOf(chatIds);
            java.util.List<Object> values = redis.opsForHash().multiGet(key(userId),
                    requested.stream().<Object>map(UUID::toString).toList());
            if (values == null || !Boolean.TRUE.equals(redis.hasKey(key(userId)))) {
                rebuildRedis(userId);
                values = redis.opsForHash().multiGet(key(userId),
                        requested.stream().<Object>map(UUID::toString).toList());
            }
            Map<UUID, Long> result = new HashMap<>();
            if (values != null) {
                for (int i = 0; i < requested.size() && i < values.size(); i++) {
                    Object value = values.get(i);
                    result.put(requested.get(i), value == null ? 0L : Long.parseLong(value.toString()));
                }
            }
            return Map.copyOf(result);
        }, () -> local.getAll(userId, chatIds));
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Map<UUID, Long> rebuild(UUID userId) {
        return circuit.execute("unread-rebuild", () -> rebuildRedis(userId), () -> local.rebuild(userId));
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void refreshChat(UUID userId, UUID chatId) {
        circuit.execute("unread-refresh-chat", () -> {
            long count = receipts.countUnreadByUserAndChat(userId, chatId,
                    java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC));
            String key = key(userId);
            if (count == 0) {
                redis.opsForHash().delete(key, chatId.toString());
                Long size = redis.opsForHash().size(key);
                if (size == null || size == 0) {
                    redis.delete(key);
                } else {
                    redis.expire(key, java.time.Duration.ofSeconds(ttlSeconds));
                }
            } else {
                redis.opsForHash().put(key, chatId.toString(), Long.toString(count));
                redis.expire(key, java.time.Duration.ofSeconds(ttlSeconds));
            }
            return true;
        }, () -> {
            local.refreshChat(userId, chatId);
            return false;
        });
    }

    private Map<UUID, Long> rebuildRedis(UUID userId) {
        Map<UUID, Long> rebuilt = new HashMap<>();
        for (Object[] row : receipts.countUnreadByChatForUser(userId,
                java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC))) {
            rebuilt.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        String key = key(userId);
        redis.delete(key);
        if (!rebuilt.isEmpty()) {
            Map<String, String> values = new HashMap<>();
            rebuilt.forEach((chatId, count) -> values.put(chatId.toString(), count.toString()));
            redis.opsForHash().putAll(key, values);
            redis.expire(key, java.time.Duration.ofSeconds(ttlSeconds));
        }
        return Map.copyOf(rebuilt);
    }

    private String key(UUID userId) {
        return KEY_PREFIX + userId;
    }
}
