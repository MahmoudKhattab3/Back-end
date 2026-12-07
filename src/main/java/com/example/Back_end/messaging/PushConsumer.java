package com.example.Back_end.messaging;

import com.example.Back_end.dto.response.MessageResponse;
import com.example.Back_end.entity.Message;
import com.example.Back_end.entity.MessageReceipt;
import com.example.Back_end.entity.MessageReceiptId;
import com.example.Back_end.enums.MessageStatus;
import com.example.Back_end.config.InstanceIdProvider;
import com.example.Back_end.presence.PresenceService;
import com.example.Back_end.repository.MessageReceiptRepository;
import com.example.Back_end.repository.MessageRepository;
import com.example.Back_end.service.ReceiptService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.rabbitmq.client.Channel;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.stereotype.Component;

@Component
public class PushConsumer {
    private static final Logger log = LoggerFactory.getLogger(PushConsumer.class);
    private final ObjectMapper mapper;
    private final MessageRepository messages;
    private final MessageReceiptRepository receipts;
    private final ReceiptService receiptService;
    private final PresenceService presence;
    private final InstanceIdProvider instanceIdProvider;
    private final SimpUserRegistry userRegistry;
    private final SimpMessagingTemplate messaging;

    public PushConsumer(
            ObjectMapper mapper,
            MessageRepository messages,
            MessageReceiptRepository receipts,
            ReceiptService receiptService,
            PresenceService presence,
            InstanceIdProvider instanceIdProvider,
            SimpUserRegistry userRegistry,
            SimpMessagingTemplate messaging) {
        this.mapper = mapper;
        this.messages = messages;
        this.receipts = receipts;
        this.receiptService = receiptService;
        this.presence = presence;
        this.instanceIdProvider = instanceIdProvider;
        this.userRegistry = userRegistry;
        this.messaging = messaging;
    }

    @RabbitListener(queues = "#{@instancePushQueue.name}")
    public void receive(org.springframework.amqp.core.Message rabbitMessage, Channel channel) throws Exception {
        long deliveryTag = rabbitMessage.getMessageProperties().getDeliveryTag();
        DeliveryPushEvent event;
        try {
            JsonNode root = mapper.readTree(rabbitMessage.getBody());
            if ("TYPING".equals(root.path("eventType").asText())) {
                TypingPushEvent typingEvent = mapper.treeToValue(root, TypingPushEvent.class);
                deliverTyping(typingEvent);
                channel.basicAck(deliveryTag, false);
                return;
            }
            event = mapper.treeToValue(root, DeliveryPushEvent.class);
            if (event.messageId() == null || event.recipientId() == null || event.chatId() == null) {
                throw new IllegalArgumentException("Push event is missing identifiers");
            }
        } catch (Exception poison) {
            channel.basicAck(deliveryTag, false);
            log.warn("invalid ephemeral push event discarded exception={}", poison.getClass().getSimpleName());
            return;
        }

        try {
            Optional<MessageReceipt> receipt = receipts.findById(
                    new MessageReceiptId(event.messageId(), event.recipientId()));
            if (receipt.isEmpty() || receipt.get().getStatus() != MessageStatus.PENDING) {
                channel.basicAck(deliveryTag, false);
                return;
            }

            Optional<Message> message = messages.findWithSenderById(event.messageId());
            if (message.isEmpty()) {
                channel.basicAck(deliveryTag, false);
                return;
            }
            OffsetDateTime expiresAt = message.get().getExpiresAt();
            if (expiresAt != null && !expiresAt.isAfter(OffsetDateTime.now(ZoneOffset.UTC))) {
                receiptService.markExpired(event.messageId());
                channel.basicAck(deliveryTag, false);
                return;
            }

            SimpUser localUser = userRegistry.getUser(event.recipientId().toString());
            if (localUser == null || localUser.getSessions().isEmpty()) {
                presence.removeSessionsForInstance(event.recipientId(), instanceIdProvider.getInstanceId());
                channel.basicAck(deliveryTag, false);
                log.debug("local socket missing; stale presence removed messageId={} recipientId={}",
                        event.messageId(), event.recipientId());
                return;
            }

            Message value = message.get();
            MessageResponse payload = new MessageResponse(value.getId(), event.chatId(),
                    value.getSender() == null ? null : value.getSender().getId(),
                    value.getContentType(), value.getBody(), value.getSentAt(), "sent");
            messaging.convertAndSendToUser(event.recipientId().toString(), "/queue/messages", payload);
            receipts.recordPushAttempt(event.messageId(), event.recipientId(), OffsetDateTime.now(ZoneOffset.UTC));
            channel.basicAck(deliveryTag, false);
            log.debug("message pushed to local sessions messageId={} recipientId={} instanceId={}",
                    event.messageId(), event.recipientId(), instanceIdProvider.getInstanceId());
        } catch (Exception failure) {
            // Push events are ephemeral; durable PostgreSQL PENDING state drives retries/reconnect delivery.
            channel.basicAck(deliveryTag, false);
            log.warn("push attempt failed messageId={} recipientId={} exception={}",
                    event.messageId(), event.recipientId(), failure.getClass().getSimpleName());
        }
    }

    private void deliverTyping(TypingPushEvent event) {
        if (event.chatId() == null || event.recipientId() == null || event.senderId() == null) {
            return;
        }
        SimpUser localUser = userRegistry.getUser(event.recipientId().toString());
        if (localUser == null || localUser.getSessions().isEmpty()) {
            presence.removeSessionsForInstance(event.recipientId(), instanceIdProvider.getInstanceId());
            return;
        }
        messaging.convertAndSendToUser(event.recipientId().toString(), "/queue/typing",
                new TypingNotification(event.chatId(), event.senderId(), event.typing()));
    }

    public record TypingNotification(java.util.UUID chatId, java.util.UUID userId, boolean typing) {}
}
