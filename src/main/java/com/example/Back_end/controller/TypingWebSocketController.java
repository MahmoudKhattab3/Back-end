package com.example.Back_end.controller;

import com.example.Back_end.aspect.NoLog;
import com.example.Back_end.dto.request.TypingRequest;
import com.example.Back_end.dto.response.WsErrorResponse;
import com.example.Back_end.exception.BadRequestException;
import com.example.Back_end.messaging.DeliveryEventPublisher;
import com.example.Back_end.messaging.TypingPushEvent;
import com.example.Back_end.presence.PresenceService;
import com.example.Back_end.repository.ConversationMemberRepository;
import com.example.Back_end.service.ChatAccessValidator;
import com.example.Back_end.service.RateLimiter;
import com.example.Back_end.service.TypingService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.Principal;
import java.util.UUID;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

@Controller
public class TypingWebSocketController {
    private final ChatAccessValidator access;
    private final ConversationMemberRepository members;
    private final PresenceService presence;
    private final TypingService typing;
    private final RateLimiter rateLimiter;
    private final DeliveryEventPublisher publisher;
    private final ObjectMapper mapper;
    private final SimpMessagingTemplate messaging;

    public TypingWebSocketController(
            ChatAccessValidator access,
            ConversationMemberRepository members,
            PresenceService presence,
            TypingService typing,
            RateLimiter rateLimiter,
            DeliveryEventPublisher publisher,
            ObjectMapper mapper,
            SimpMessagingTemplate messaging) {
        this.access = access;
        this.members = members;
        this.presence = presence;
        this.typing = typing;
        this.rateLimiter = rateLimiter;
        this.publisher = publisher;
        this.mapper = mapper;
        this.messaging = messaging;
    }

    @NoLog
    @MessageMapping("/chat.typing")
    public void typing(TypingRequest request, Principal principal) throws JsonProcessingException {
        UUID userId = userId(principal);
        if (request == null || request.chatId() == null) {
            throw new BadRequestException("chatId is required");
        }
        access.assertParticipant(request.chatId(), userId);
        if (!rateLimiter.allowTyping(userId)) {
            messaging.convertAndSendToUser(userId.toString(), "/queue/errors",
                    new WsErrorResponse("RATE_LIMITED", "Typing rate limit exceeded"));
            return;
        }

        typing.setTyping(request.chatId(), userId, request.typing());
        for (var member : members.findByConversationId(request.chatId())) {
            UUID recipientId = member.getUser().getId();
            if (recipientId.equals(userId)) {
                continue;
            }
            var instances = presence.lookupInstances(recipientId);
            if (instances.isPresent() && instances.get().isEmpty()) {
                continue;
            }
            String payload = mapper.writeValueAsString(new TypingPushEvent(
                    "TYPING", request.chatId(), recipientId, userId, request.typing()));
            if (instances.isEmpty()) {
                publisher.publishFanoutPush(payload);
            } else {
                for (String instanceId : instances.get()) {
                    publisher.publishTargetedPush(instanceId, payload);
                }
            }
        }
    }

    private UUID userId(Principal principal) {
        if (principal == null) {
            throw new BadRequestException("An authenticated STOMP session is required");
        }
        try {
            return UUID.fromString(principal.getName());
        } catch (IllegalArgumentException exception) {
            throw new BadRequestException("Authenticated STOMP principal is invalid");
        }
    }
}
