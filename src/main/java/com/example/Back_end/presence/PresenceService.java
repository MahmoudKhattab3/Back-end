package com.example.Back_end.presence;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface PresenceService {
    void register(UUID userId, String sessionId);
    void unregister(UUID userId, String sessionId);
    void heartbeat(UUID userId, String sessionId);
    void heartbeatAllLocalSessions();
    boolean isOnline(UUID userId);
    Set<String> getInstances(UUID userId);
    /** Empty Optional means the distributed presence store could not be consulted. */
    Optional<Set<String>> lookupInstances(UUID userId);
    Set<UUID> getOnlineUserIds(Collection<UUID> userIds);
    void removeSessionsForInstance(UUID userId, String instanceId);
}
