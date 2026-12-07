package com.example.Back_end.security;

import com.example.Back_end.entity.User;
import com.example.Back_end.aspect.NoLog;
import com.example.Back_end.repository.UserRepository;
import com.example.Back_end.presence.PresenceService;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
@NoLog
public class WebSocketAuthChannelInterceptor implements ChannelInterceptor {
    private final JwtService jwtService;
    private final UserRepository users;
    private final PresenceService presence;

    public WebSocketAuthChannelInterceptor(JwtService jwtService, UserRepository users, PresenceService presence) {
        this.jwtService = jwtService;
        this.users = users;
        this.presence = presence;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        if (accessor.getCommand() == StompCommand.CONNECT) {
            authenticate(accessor);
        } else if (accessor.getCommand() == StompCommand.SUBSCRIBE) {
            requireAuthenticated(accessor);
            String destination = accessor.getDestination();
            if (destination == null || !destination.startsWith("/user/queue/")) {
                throw new MessagingException("Subscriptions are limited to /user/queue/**");
            }
            refreshPresence(accessor);
        } else if (accessor.getCommand() == StompCommand.SEND) {
            requireAuthenticated(accessor);
            String destination = accessor.getDestination();
            if (destination == null || !destination.startsWith("/app/")) {
                throw new MessagingException("Client messages must use an /app/** destination");
            }
            refreshPresence(accessor);
        }
        return message;
    }

    private void authenticate(StompHeaderAccessor accessor) {
        List<String> authorizationHeaders = accessor.getNativeHeader("Authorization");
        String authorization = authorizationHeaders == null || authorizationHeaders.isEmpty()
                ? null
                : authorizationHeaders.get(0);
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new MessagingException("A bearer token is required for STOMP CONNECT");
        }

        String subject;
        try {
            subject = jwtService.extractSubject(authorization.substring("Bearer ".length()).trim());
        } catch (RuntimeException exception) {
            throw new MessagingException("Invalid STOMP bearer token", exception);
        }

        User user = users.findByEmail(subject)
                .orElseThrow(() -> new MessagingException("Invalid STOMP bearer token"));
        UUID userId = user.getId();
        Principal principal = new UsernamePasswordAuthenticationToken(userId.toString(), null, List.of());
        accessor.setUser(principal);
    }

    private void requireAuthenticated(StompHeaderAccessor accessor) {
        if (accessor.getUser() == null) {
            throw new MessagingException("STOMP session is not authenticated");
        }
    }

    private void refreshPresence(StompHeaderAccessor accessor) {
        try {
            presence.heartbeat(java.util.UUID.fromString(accessor.getUser().getName()), accessor.getSessionId());
        } catch (RuntimeException ignored) {
            // Redis and its in-memory fallback must not block a valid WebSocket request.
        }
    }
}
