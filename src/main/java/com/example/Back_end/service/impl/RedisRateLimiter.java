package com.example.Back_end.service.impl;

import com.example.Back_end.presence.RedisCircuitBreaker;
import com.example.Back_end.service.RateLimiter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
@Primary
@ConditionalOnProperty(prefix = "app.redis", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RedisRateLimiter implements RateLimiter {
    private static final String SCRIPT_TEXT = "local n=redis.call('INCR',KEYS[1]); "
            + "if n==1 then redis.call('PEXPIRE',KEYS[1],ARGV[1]); end; return n";
    private static final DefaultRedisScript<Long> INCREMENT_SCRIPT = new DefaultRedisScript<>(SCRIPT_TEXT, Long.class);
    private final StringRedisTemplate redis;
    private final RedisCircuitBreaker circuit;
    private final LocalRateLimiter local;
    private final int sendLimit;
    private final int typingLimit;
    private final int loginLimit;

    public RedisRateLimiter(
            StringRedisTemplate redis,
            RedisCircuitBreaker circuit,
            LocalRateLimiter local,
            @Value("${app.messaging.rate-limit-per-minute:60}") int sendLimit,
            @Value("${app.messaging.typing-rate-limit-per-minute:30}") int typingLimit,
            @Value("${app.auth.login-rate-limit-per-minute:10}") int loginLimit) {
        this.redis = redis;
        this.circuit = circuit;
        this.local = local;
        this.sendLimit = sendLimit;
        this.typingLimit = typingLimit;
        this.loginLimit = loginLimit;
    }

    @Override
    public boolean allowSend(UUID userId) {
        return allow("send", userId.toString(), sendLimit, () -> local.allowSend(userId));
    }

    @Override
    public boolean allowTyping(UUID userId) {
        return allow("typing", userId.toString(), typingLimit, () -> local.allowTyping(userId));
    }

    @Override
    public boolean allowLogin(String remoteAddress) {
        String ipHash = sha256(remoteAddress == null ? "unknown" : remoteAddress);
        return allow("login", ipHash, loginLimit, () -> local.allowLogin(remoteAddress));
    }

    private boolean allow(String category, String identity, int limit, java.util.function.Supplier<Boolean> fallback) {
        return circuit.execute("rate-limit-" + category, () -> {
            Long count = redis.execute(INCREMENT_SCRIPT, List.of("chat:rl:" + category + ":" + identity),
                    Long.toString(Duration.ofMinutes(1).toMillis()));
            return count != null && count <= Math.max(1, limit);
        }, fallback);
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
