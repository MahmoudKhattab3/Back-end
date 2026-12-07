package com.example.Back_end.presence;

import java.security.Principal;
import java.util.UUID;
import com.example.Back_end.messaging.PendingMessageDispatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;

@Component
public class WebSocketPresenceEventListener {
    private static final Logger log = LoggerFactory.getLogger(WebSocketPresenceEventListener.class);
    private final PresenceService presence;
    private final LocalPresenceService local;
    private final PendingMessageDispatcher pendingMessages;

    public WebSocketPresenceEventListener(
            PresenceService presence, LocalPresenceService local, PendingMessageDispatcher pendingMessages) {
        this.presence = presence;
        this.local = local;
        this.pendingMessages = pendingMessages;
    }

    @EventListener
    public void connected(SessionConnectEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        UUID userId = userId(event.getUser());
        if (userId == null || accessor.getSessionId() == null) {
            return;
        }
        presence.register(userId, accessor.getSessionId());
        log.info("websocket connected userId={} sessionId={}", userId, accessor.getSessionId());
    }

    @EventListener
    public void subscribed(SessionSubscribeEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        UUID userId = userId(event.getUser());
        if (userId == null || accessor.getSessionId() == null) {
            return;
        }
        presence.register(userId, accessor.getSessionId());
        if ("/user/queue/messages".equals(accessor.getDestination())) {
            pendingMessages.dispatch(userId);
        }
    }

    @EventListener
    public void disconnected(SessionDisconnectEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        String sessionId = accessor.getSessionId();
        UUID userId = userId(event.getUser());
        if (userId == null && sessionId != null) {
            userId = local.userIdForSession(sessionId);
        }
        if (userId == null || sessionId == null) {
            return;
        }
        presence.unregister(userId, sessionId);
        log.info("websocket disconnected userId={} sessionId={}", userId, sessionId);
    }

    private UUID userId(Principal principal) {
        if (principal == null) {
            return null;
        }
        try {
            return UUID.fromString(principal.getName());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
