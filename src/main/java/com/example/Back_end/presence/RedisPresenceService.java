package com.example.Back_end.presence;

import com.example.Back_end.config.InstanceIdProvider;
import com.example.Back_end.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@Primary
@ConditionalOnProperty(prefix = "app.redis", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RedisPresenceService implements PresenceService {
    private static final String KEY_PREFIX = "chat:presence:";
    private final StringRedisTemplate redis;
    private final LocalPresenceService local;
    private final RedisCircuitBreaker circuit;
    private final UserRepository users;
    private final String instanceId;
    private final long ttlSeconds;

    public RedisPresenceService(
            StringRedisTemplate redis,
            LocalPresenceService local,
            RedisCircuitBreaker circuit,
            UserRepository users,
            InstanceIdProvider instanceIdProvider,
            @Value("${app.presence.ttl-seconds:60}") long ttlSeconds) {
        this.redis = redis;
        this.local = local;
        this.circuit = circuit;
        this.users = users;
        this.instanceId = instanceIdProvider.getInstanceId();
        this.ttlSeconds = Math.max(1, ttlSeconds);
    }

    @Override
    public void register(UUID userId, String sessionId) {
        local.register(userId, sessionId);
        refresh(userId, sessionId, "register");
    }

    @Override
    public void unregister(UUID userId, String sessionId) {
        local.unregister(userId, sessionId);
        circuit.execute("disconnect", () -> {
            String key = key(userId);
            redis.opsForHash().delete(key, sessionId);
            Long remaining = redis.opsForHash().size(key);
            if (remaining == null || remaining == 0) {
                redis.delete(key);
                users.updateLastSeenAt(userId, OffsetDateTime.now(ZoneOffset.UTC));
            }
            return true;
        }, () -> {
            if (!local.isOnline(userId)) {
                users.updateLastSeenAt(userId, OffsetDateTime.now(ZoneOffset.UTC));
            }
            return false;
        });
    }

    @Override
    public void heartbeat(UUID userId, String sessionId) {
        local.heartbeat(userId, sessionId);
        refresh(userId, sessionId, "heartbeat");
    }

    @Override
    public void heartbeatAllLocalSessions() {
        for (LocalPresenceService.LocalSession session : local.localSessions()) {
            heartbeat(session.userId(), session.sessionId());
        }
    }

    @Override
    public boolean isOnline(UUID userId) {
        return !getInstances(userId).isEmpty();
    }

    @Override
    public Set<String> getInstances(UUID userId) {
        return lookupInstances(userId).orElseGet(() -> local.getInstances(userId));
    }

    @Override
    public Optional<Set<String>> lookupInstances(UUID userId) {
        return circuit.execute("presence-lookup", () -> {
            Map<Object, Object> entries = redis.opsForHash().entries(key(userId));
            long now = System.currentTimeMillis();
            Set<String> instances = new HashSet<>();
            List<Object> staleSessions = new ArrayList<>();
            long lastHeartbeat = 0;
            for (Map.Entry<Object, Object> entry : entries.entrySet()) {
                PresenceValue value = parse(String.valueOf(entry.getValue()));
                if (value == null || now - value.heartbeatAtMillis() > ttlSeconds * 1000) {
                    staleSessions.add(entry.getKey());
                    if (value != null) lastHeartbeat = Math.max(lastHeartbeat, value.heartbeatAtMillis());
                } else {
                    instances.add(value.instanceId());
                }
            }
            if (!staleSessions.isEmpty()) {
                redis.opsForHash().delete(key(userId), staleSessions.toArray());
            }
            if (instances.isEmpty()) {
                redis.delete(key(userId));
                if (!entries.isEmpty() && !staleSessions.isEmpty()) {
                    long lastSeenMillis = lastHeartbeat == 0 ? now : lastHeartbeat;
                    users.updateLastSeenAt(userId, OffsetDateTime.ofInstant(
                            Instant.ofEpochMilli(lastSeenMillis), ZoneOffset.UTC));
                }
            } else {
                redis.expire(key(userId), java.time.Duration.ofSeconds(ttlSeconds * 2));
            }
            return Optional.of(Set.copyOf(instances));
        }, Optional::empty);
    }

    @Override
    public Set<UUID> getOnlineUserIds(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Set.of();
        }
        Set<UUID> online = new HashSet<>();
        for (UUID userId : userIds) {
            if (isOnline(userId)) online.add(userId);
        }
        return Set.copyOf(online);
    }

    @Override
    public void removeSessionsForInstance(UUID userId, String ownerInstanceId) {
        local.removeSessionsForInstance(userId, ownerInstanceId);
        circuit.execute("remove-stale-instance-sessions", () -> {
            String key = key(userId);
            Map<Object, Object> entries = redis.opsForHash().entries(key);
            List<Object> staleSessions = entries.entrySet().stream()
                    .filter(entry -> {
                        PresenceValue value = parse(String.valueOf(entry.getValue()));
                        return value != null && ownerInstanceId.equals(value.instanceId());
                    })
                    .map(Map.Entry::getKey)
                    .toList();
            if (!staleSessions.isEmpty()) {
                redis.opsForHash().delete(key, staleSessions.toArray());
            }
            Long remaining = redis.opsForHash().size(key);
            if (remaining == null || remaining == 0) {
                redis.delete(key);
                users.updateLastSeenAt(userId, OffsetDateTime.now(ZoneOffset.UTC));
            }
            return true;
        }, () -> false);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void removeStaleEntriesFromThisInstanceAtStartup() {
        circuit.execute("startup-cleanup", () -> {
            StringRedisSerializer serializer = new StringRedisSerializer();
            redis.execute((RedisCallback<Void>) connection -> {
                ScanOptions options = ScanOptions.scanOptions().match(KEY_PREFIX + "*").count(500).build();
                try (Cursor<byte[]> cursor = connection.scan(options)) {
                    while (cursor.hasNext()) {
                        byte[] key = cursor.next();
                        Map<byte[], byte[]> entries = connection.hashCommands().hGetAll(key);
                        for (Map.Entry<byte[], byte[]> entry : entries.entrySet()) {
                            String value = serializer.deserialize(entry.getValue());
                            PresenceValue parsed = value == null ? null : parse(value);
                            if (parsed != null && instanceId.equals(parsed.instanceId())) {
                                connection.hashCommands().hDel(key, entry.getKey());
                            }
                        }
                        if (connection.hashCommands().hLen(key) == 0) {
                            connection.keyCommands().del(key);
                        }
                    }
                }
                return null;
            });
            return true;
        }, () -> false);
    }

    @Scheduled(fixedDelayString = "${app.presence.cleanup-interval-ms:20000}")
    public void cleanExpiredSessions() {
        circuit.execute("presence-stale-session-cleanup", () -> {
            StringRedisSerializer serializer = new StringRedisSerializer();
            Set<UUID> userIds = redis.execute((RedisCallback<Set<UUID>>) connection -> {
                Set<UUID> found = new HashSet<>();
                ScanOptions options = ScanOptions.scanOptions().match(KEY_PREFIX + "*").count(500).build();
                try (Cursor<byte[]> cursor = connection.scan(options)) {
                    while (cursor.hasNext()) {
                        String rawKey = serializer.deserialize(cursor.next());
                        if (rawKey == null) continue;
                        try {
                            found.add(UUID.fromString(rawKey.substring(KEY_PREFIX.length())));
                        } catch (IllegalArgumentException ignored) {
                            // Ignore keys outside the expected presence-key format.
                        }
                    }
                }
                return found;
            });
            if (userIds != null) userIds.forEach(this::lookupInstances);
            return true;
        }, () -> false);
    }

    @PreDestroy
    public void removeThisInstancesSessionsOnShutdown() {
        for (LocalPresenceService.LocalSession session : local.localSessions()) {
            unregister(session.userId(), session.sessionId());
        }
    }

    private void refresh(UUID userId, String sessionId, String operation) {
        LocalPresenceService.LocalSession session = local.localSession(userId, sessionId);
        if (session == null) {
            return;
        }
        String value = instanceId + "|" + session.connectedAtMillis() + "|" + session.heartbeatAtMillis();
        circuit.execute(operation, () -> {
            String key = key(userId);
            redis.opsForHash().put(key, sessionId, value);
            redis.expire(key, java.time.Duration.ofSeconds(ttlSeconds * 2));
            return true;
        }, () -> false);
    }

    private boolean hasFreshValue(Object response, long now) {
        if (!(response instanceof Map<?, ?> entries)) {
            return false;
        }
        for (Object rawValue : entries.values()) {
            String value = rawValue instanceof byte[] bytes
                    ? new String(bytes, StandardCharsets.UTF_8)
                    : String.valueOf(rawValue);
            PresenceValue parsed = parse(value);
            if (parsed != null && now - parsed.heartbeatAtMillis() <= ttlSeconds * 1000) {
                return true;
            }
        }
        return false;
    }

    private PresenceValue parse(String value) {
        String[] parts = value.split("\\|", 3);
        if (parts.length != 3) {
            return null;
        }
        try {
            return new PresenceValue(parts[0], Long.parseLong(parts[1]), Long.parseLong(parts[2]));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private String key(UUID userId) {
        return KEY_PREFIX + userId;
    }

    private record PresenceValue(String instanceId, long connectedAtMillis, long heartbeatAtMillis) {}
}
