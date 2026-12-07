package com.example.Back_end.service.impl;

import com.example.Back_end.presence.RedisCircuitBreaker;
import com.example.Back_end.service.DistributedLock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
@Primary
@ConditionalOnProperty(prefix = "app.redis", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RedisDistributedLock implements DistributedLock {
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('GET',KEYS[1]) == ARGV[1] then return redis.call('DEL',KEYS[1]) else return 0 end",
            Long.class);
    private final StringRedisTemplate redis;
    private final RedisCircuitBreaker circuit;
    private final LocalDistributedLock local;

    public RedisDistributedLock(StringRedisTemplate redis, RedisCircuitBreaker circuit, LocalDistributedLock local) {
        this.redis = redis;
        this.circuit = circuit;
        this.local = local;
    }

    @Override
    public Optional<Lease> tryAcquire(String jobName, Duration leaseDuration) {
        String key = "chat:lock:" + jobName;
        String token = UUID.randomUUID().toString();
        Duration lease = Duration.ofMillis(Math.max(1, leaseDuration.toMillis()));
        return circuit.execute("distributed-lock", () -> {
            Boolean acquired = redis.opsForValue().setIfAbsent(key, token, lease);
            if (!Boolean.TRUE.equals(acquired)) {
                return Optional.empty();
            }
            return Optional.of(() -> circuit.execute("distributed-lock-release", () -> {
                redis.execute(RELEASE_SCRIPT, List.of(key), token);
                return true;
            }, () -> false));
        }, () -> local.tryAcquire(jobName, lease));
    }
}
