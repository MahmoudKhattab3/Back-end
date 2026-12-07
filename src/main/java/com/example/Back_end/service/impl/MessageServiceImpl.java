package com.example.Back_end.service.impl;

import com.example.Back_end.aspect.NoLog;
import com.example.Back_end.dto.request.SendMessageRequest;
import com.example.Back_end.dto.response.ServerAckResponse;
import com.example.Back_end.entity.Conversation;
import com.example.Back_end.entity.ConversationMember;
import com.example.Back_end.entity.Message;
import com.example.Back_end.entity.MessageReceipt;
import com.example.Back_end.entity.MessageReceiptId;
import com.example.Back_end.entity.OutboxEvent;
import com.example.Back_end.entity.User;
import com.example.Back_end.enums.AckType;
import com.example.Back_end.enums.MessageStatus;
import com.example.Back_end.exception.BadRequestException;
import com.example.Back_end.repository.ConversationMemberRepository;
import com.example.Back_end.repository.ConversationRepository;
import com.example.Back_end.repository.MessageReceiptRepository;
import com.example.Back_end.repository.MessageRepository;
import com.example.Back_end.repository.OutboxEventRepository;
import com.example.Back_end.repository.UserRepository;
import com.example.Back_end.service.ChatAccessValidator;
import com.example.Back_end.service.MessageService;
import com.example.Back_end.service.UnreadCounterEventListener;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MessageServiceImpl implements MessageService {
    private final MessageRepository messages;
    private final MessageReceiptRepository receipts;
    private final OutboxEventRepository outbox;
    private final ConversationRepository conversations;
    private final ConversationMemberRepository members;
    private final UserRepository users;
    private final ChatAccessValidator access;
    private final ApplicationEventPublisher applicationEvents;
    private final int maxContentLength;
    private final long retentionDays;

    public MessageServiceImpl(
            MessageRepository messages,
            MessageReceiptRepository receipts,
            OutboxEventRepository outbox,
            ConversationRepository conversations,
            ConversationMemberRepository members,
            UserRepository users,
            ChatAccessValidator access,
            ApplicationEventPublisher applicationEvents,
            @Value("${app.messaging.max-content-length:4000}") int maxContentLength,
            @Value("${app.messaging.retention-days:30}") long retentionDays) {
        this.messages = messages;
        this.receipts = receipts;
        this.outbox = outbox;
        this.conversations = conversations;
        this.members = members;
        this.users = users;
        this.access = access;
        this.applicationEvents = applicationEvents;
        this.maxContentLength = maxContentLength;
        this.retentionDays = retentionDays;
    }

    @Override
    @NoLog
    @Transactional
    public ServerAckResponse send(UUID senderId, SendMessageRequest request) {
        validate(senderId, request);
        access.assertParticipant(request.chatId(), senderId);

        var duplicate = messages.findBySenderIdAndClientMessageId(senderId, request.clientMessageId().toString());
        if (duplicate.isPresent()) {
            return ackForExisting(duplicate.get(), request);
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Message message = new Message();
        message.setConversation(conversations.getReferenceById(request.chatId()));
        message.setSender(users.getReferenceById(senderId));
        message.setClientMessageId(request.clientMessageId().toString());
        message.setContentType(request.type().name().toLowerCase(java.util.Locale.ROOT));
        message.setBody(request.content());
        message.setExpiresAt(now.plusDays(retentionDays));
        message = messages.saveAndFlush(message);

        List<MessageReceipt> newReceipts = new ArrayList<>();
        for (ConversationMember member : members.findByConversationId(request.chatId())) {
            User recipient = member.getUser();
            if (recipient.getId().equals(senderId)) {
                continue;
            }
            MessageReceipt receipt = new MessageReceipt();
            receipt.setId(new MessageReceiptId(message.getId(), recipient.getId()));
            receipt.setMessage(message);
            receipt.setUser(recipient);
            receipt.setStatus(MessageStatus.PENDING);
            newReceipts.add(receipt);
            applicationEvents.publishEvent(new UnreadCounterEventListener.ReceiptCreated(
                    recipient.getId(), request.chatId()));
        }
        receipts.saveAll(newReceipts);

        OutboxEvent event = new OutboxEvent();
        event.setAggregateType("MESSAGE");
        event.setAggregateId(message.getId().toString());
        event.setEventType("MESSAGE_CREATED");
        // The outbox payload is deliberately limited to identifiers; it never contains message content.
        event.setPayload("{\"messageId\":\"" + message.getId() + "\",\"chatId\":\""
                + request.chatId() + "\"}");
        outbox.save(event);

        return new ServerAckResponse(AckType.SERVER_ACK, message.getId(), request.clientMessageId(),
                request.chatId(), message.getSentAt());
    }

    @Override
    @Transactional(readOnly = true)
    public ServerAckResponse findDuplicate(UUID senderId, SendMessageRequest request) {
        validate(senderId, request);
        access.assertParticipant(request.chatId(), senderId);
        return messages.findBySenderIdAndClientMessageId(senderId, request.clientMessageId().toString())
                .map(message -> ackForExisting(message, request))
                .orElse(null);
    }

    private void validate(UUID senderId, SendMessageRequest request) {
        if (senderId == null || request == null || request.clientMessageId() == null
                || request.chatId() == null || request.type() == null) {
            throw new BadRequestException("clientMessageId, chatId, and type are required");
        }
        if (request.content() == null || request.content().isBlank()) {
            throw new BadRequestException("Message content must not be blank");
        }
        if (request.content().length() > maxContentLength) {
            throw new BadRequestException("Message content exceeds the configured limit");
        }
        if (maxContentLength < 1 || retentionDays < 1) {
            throw new IllegalStateException("Message length and retention configuration must be positive");
        }
    }

    private ServerAckResponse ackForExisting(Message message, SendMessageRequest request) {
        if (!message.getConversation().getId().equals(request.chatId())) {
            throw new BadRequestException("clientMessageId was already used for another chat");
        }
        return new ServerAckResponse(AckType.SERVER_ACK, message.getId(), request.clientMessageId(),
                request.chatId(), message.getSentAt());
    }
}
