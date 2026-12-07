package com.example.Back_end.presence;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PresenceHeartbeatJob {
    private final PresenceService presence;

    public PresenceHeartbeatJob(PresenceService presence) {
        this.presence = presence;
    }

    @Scheduled(fixedDelayString = "${app.presence.heartbeat-interval-ms:20000}")
    public void heartbeatLocalSessions() {
        presence.heartbeatAllLocalSessions();
    }
}
