package com.example.Back_end.controller;

import com.example.Back_end.aspect.NoLog;
import com.example.Back_end.dto.request.DeliveredAckRequest;
import com.example.Back_end.dto.request.ReadAckRequest;
import com.example.Back_end.dto.response.ReceiptAckResponse;
import com.example.Back_end.enums.AckType;
import com.example.Back_end.exception.BadRequestException;
import com.example.Back_end.service.ReceiptService;
import com.example.Back_end.service.UnreadCounterService;
import com.example.Back_end.repository.MessageRepository;
import com.example.Back_end.repository.MessageReceiptRepository;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

@Controller
public class ReceiptWebSocketController {
    private final ReceiptService receipts;
    private final UnreadCounterService unread;
    private final SimpMessagingTemplate messaging;
    private final MessageRepository messages;
    private final MessageReceiptRepository receiptRepository;

    public ReceiptWebSocketController(
            ReceiptService receipts, UnreadCounterService unread, SimpMessagingTemplate messaging,
            MessageRepository messages, MessageReceiptRepository receiptRepository) {
        this.receipts = receipts;
        this.unread = unread;
        this.messaging = messaging;
        this.messages = messages;
        this.receiptRepository = receiptRepository;
    }

    @NoLog
    @MessageMapping("/chat.ack.delivered")
    public void delivered(DeliveredAckRequest request, Principal principal) {
        UUID userId = userId(principal);
        if (request == null || request.messageIds() == null || request.messageIds().isEmpty()
                || request.messageIds().size() > 100 || request.messageIds().contains(null)) {
            throw new BadRequestException("messageIds must contain between 1 and 100 message ids");
        }
        List<UUID> ids = request.messageIds().stream().distinct().toList();
        for (UUID messageId : ids) {
            if (receipts.markDelivered(messageId, userId)) {
                messages.findWithSenderById(messageId).ifPresent(message -> {
                    if (message.getSender() != null && !message.getSender().getId().equals(userId)) {
                        messaging.convertAndSendToUser(message.getSender().getId().toString(), "/queue/acks",
                                new ReceiptAckResponse(AckType.DELIVERED_ACK, message.getConversation().getId(),
                                        null, List.of(messageId)));
                    }
                });
            }
        }
        messaging.convertAndSendToUser(userId.toString(), "/queue/acks",
                new ReceiptAckResponse(AckType.DELIVERED_ACK, null, null, ids));
    }

    @NoLog
    @MessageMapping("/chat.ack.read")
    public void read(ReadAckRequest request, Principal principal) {
        UUID userId = userId(principal);
        if (request == null || request.chatId() == null || request.upToMessageId() == null) {
            throw new BadRequestException("chatId and upToMessageId are required");
        }
        receipts.markReadThrough(request.chatId(), request.upToMessageId(), userId);
        unread.refreshChat(userId, request.chatId());
        var readBySender = new java.util.HashMap<UUID, java.util.List<UUID>>();
        receiptRepository.findReadReceiptsThrough(request.chatId(), request.upToMessageId(), userId).forEach(row -> {
            UUID messageId = (UUID) row[0];
            UUID senderId = (UUID) row[1];
            readBySender.computeIfAbsent(senderId, ignored -> new java.util.ArrayList<>()).add(messageId);
        });
        readBySender.forEach((senderId, messageIds) -> messaging.convertAndSendToUser(senderId.toString(),
                "/queue/acks", new ReceiptAckResponse(AckType.READ_ACK, request.chatId(),
                        request.upToMessageId(), messageIds)));
        messaging.convertAndSendToUser(userId.toString(), "/queue/acks",
                new ReceiptAckResponse(AckType.READ_ACK, request.chatId(), request.upToMessageId(), List.of()));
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
