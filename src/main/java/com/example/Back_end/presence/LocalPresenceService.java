package com.example.Back_end.presence;

import com.example.Back_end.config.InstanceIdProvider;
import com.example.Back_end.repository.UserRepository;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Service
public class LocalPresenceService implements PresenceService {
    public record LocalSession(UUID userId, String sessionId, long connectedAtMillis, long heartbeatAtMillis) {}
    private record SessionState(long connectedAtMillis, long heartbeatAtMillis) {}

    private final String instanceId;
    private final UserRepository users;
    private final boolean redisEnabled;
    private final ConcurrentHashMap<UUID, ConcurrentHashMap<String, SessionState>> sessions = new ConcurrentHashMap<>();

    public LocalPresenceService(InstanceIdProvider instanceIdProvider, UserRepository users,
            @Value("${app.redis.enabled:true}") boolean redisEnabled) {
        this.instanceId = instanceIdProvider.getInstanceId();
        this.users = users;
        this.redisEnabled = redisEnabled;
    }

    @Override
    public void register(UUID userId, String sessionId) {
        long now = System.currentTimeMillis();
        sessions.computeIfAbsent(userId, ignored -> new ConcurrentHashMap<>())
                .compute(sessionId, (id, state) -> state == null
                        ? new SessionState(now, now)
                        : new SessionState(state.connectedAtMillis(), now));
    }

    @Override
    public void unregister(UUID userId, String sessionId) {
        var remaining = sessions.computeIfPresent(userId, (id, userSessions) -> {
            userSessions.remove(sessionId);
            return userSessions.isEmpty() ? null : userSessions;
        });
        if (remaining == null && !redisEnabled) {
            users.updateLastSeenAt(userId, OffsetDateTime.now(ZoneOffset.UTC));
        }
    }

    @Override
    public void heartbeat(UUID userId, String sessionId) {
        long now = System.currentTimeMillis();
        sessions.computeIfAbsent(userId, ignored -> new ConcurrentHashMap<>())
                .compute(sessionId, (id, state) -> state == null
                        ? new SessionState(now, now)
                        : new SessionState(state.connectedAtMillis(), now));
    }

    @Override
    public void heartbeatAllLocalSessions() {
        long now = System.currentTimeMillis();
        sessions.values().forEach(userSessions -> userSessions.replaceAll((sessionId, state) ->
                new SessionState(state.connectedAtMillis(), now)));
    }

    @Override
    public boolean isOnline(UUID userId) {
        return sessions.containsKey(userId) && !sessions.get(userId).isEmpty();
    }

    @Override
    public Set<String> getInstances(UUID userId) {
        return isOnline(userId) ? Set.of(instanceId) : Set.of();
    }

    @Override
    public Optional<Set<String>> lookupInstances(UUID userId) {
        return Optional.empty();
    }

    @Override
    public Set<UUID> getOnlineUserIds(Collection<UUID> userIds) {
        return userIds.stream().filter(this::isOnline).collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public void removeSessionsForInstance(UUID userId, String ownerInstanceId) {
        if (instanceId.equals(ownerInstanceId)) {
            sessions.remove(userId);
        }
    }

    public UUID userIdForSession(String sessionId) {
        for (Map.Entry<UUID, ConcurrentHashMap<String, SessionState>> user : sessions.entrySet()) {
            if (user.getValue().containsKey(sessionId)) {
                return user.getKey();
            }
        }
        return null;
    }

    public Set<LocalSession> localSessions() {
        return sessions.entrySet().stream()
                .flatMap(user -> user.getValue().entrySet().stream()
                        .map(session -> new LocalSession(user.getKey(), session.getKey(),
                                session.getValue().connectedAtMillis(), session.getValue().heartbeatAtMillis())))
                .collect(Collectors.toUnmodifiableSet());
    }

    public LocalSession localSession(UUID userId, String sessionId) {
        SessionState state = sessions.getOrDefault(userId, new ConcurrentHashMap<>()).get(sessionId);
        return state == null ? null
                : new LocalSession(userId, sessionId, state.connectedAtMillis(), state.heartbeatAtMillis());
    }
}
