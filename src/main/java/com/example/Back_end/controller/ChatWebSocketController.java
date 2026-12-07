package com.example.Back_end.controller;

import com.example.Back_end.aspect.NoLog;
import com.example.Back_end.dto.request.SendMessageRequest;
import com.example.Back_end.dto.response.ServerAckResponse;
import com.example.Back_end.dto.response.WsErrorResponse;
import com.example.Back_end.exception.BadRequestException;
import com.example.Back_end.service.MessageService;
import com.example.Back_end.service.RateLimiter;
import java.security.Principal;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Controller
public class ChatWebSocketController {
    private static final Logger log = LoggerFactory.getLogger(ChatWebSocketController.class);
    private final MessageService messages;
    private final SimpMessagingTemplate messaging;
    private final RateLimiter rateLimiter;

    public ChatWebSocketController(MessageService messages, SimpMessagingTemplate messaging, RateLimiter rateLimiter) {
        this.messages = messages;
        this.messaging = messaging;
        this.rateLimiter = rateLimiter;
    }

    @NoLog
    @MessageMapping("/chat.send")
    public void send(SendMessageRequest request, Principal principal) {
        UUID senderId = authenticatedUserId(principal);
        log.debug("message send received senderId={} chatId={} clientMessageId={} contentLength={}",
                senderId, request == null ? null : request.chatId(),
                request == null ? null : request.clientMessageId(),
                request == null || request.content() == null ? 0 : request.content().length());
        if (!rateLimiter.allowSend(senderId)) {
            messaging.convertAndSendToUser(senderId.toString(), "/queue/errors",
                    new WsErrorResponse("RATE_LIMITED", "Message rate limit exceeded"));
            return;
        }
        ServerAckResponse ack;
        try {
            ack = messages.send(senderId, request);
        } catch (DataIntegrityViolationException race) {
            // A concurrent retry can win the sender/clientMessageId unique constraint.
            // The failed transaction has rolled back before we perform this lookup.
            ack = messages.findDuplicate(senderId, request);
            if (ack == null) {
                throw race;
            }
        }
        // MessageService.send returns only after its PostgreSQL transaction commits.
        messaging.convertAndSendToUser(senderId.toString(), "/queue/acks", ack);
    }

    private UUID authenticatedUserId(Principal principal) {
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
