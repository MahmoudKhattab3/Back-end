package com.example.Back_end.messaging;

import com.example.Back_end.config.RabbitConfig;
import com.example.Back_end.entity.Message;
import com.example.Back_end.entity.MessageReceipt;
import com.example.Back_end.enums.MessageStatus;
import com.example.Back_end.repository.MessageReceiptRepository;
import com.example.Back_end.repository.MessageRepository;
import com.example.Back_end.service.ReceiptService;
import com.example.Back_end.presence.PresenceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class DeliveryConsumer {
    private static final Logger log = LoggerFactory.getLogger(DeliveryConsumer.class);
    private final ObjectMapper mapper;
    private final DeliveryEventPublisher publisher;
    private final MessageRepository messages;
    private final MessageReceiptRepository receipts;
    private final ReceiptService receiptService;
    private final PresenceService presence;
    private final int maxRetries;

    public DeliveryConsumer(
            ObjectMapper mapper,
            DeliveryEventPublisher publisher,
            MessageRepository messages,
            MessageReceiptRepository receipts,
            ReceiptService receiptService,
            PresenceService presence,
            @Value("${app.rabbit.max-retries:3}") int maxRetries) {
        this.mapper = mapper;
        this.publisher = publisher;
        this.messages = messages;
        this.receipts = receipts;
        this.receiptService = receiptService;
        this.presence = presence;
        this.maxRetries = maxRetries;
    }

    @RabbitListener(queues = RabbitConfig.DELIVERY_QUEUE)
    public void receive(org.springframework.amqp.core.Message rabbitMessage, Channel channel) throws Exception {
        long deliveryTag = rabbitMessage.getMessageProperties().getDeliveryTag();
        MessageCreatedEvent event;
        try {
            event = mapper.readValue(rabbitMessage.getBody(), MessageCreatedEvent.class);
            if (event.messageId() == null || event.chatId() == null) {
                throw new IllegalArgumentException("Delivery event is missing identifiers");
            }
        } catch (Exception poison) {
            try {
                publisher.publishToDlq(rabbitMessage.getBody());
                channel.basicAck(deliveryTag, false);
                log.error("invalid delivery event moved to DLQ exception={}", poison.getClass().getSimpleName());
            } catch (Exception publishFailure) {
                channel.basicNack(deliveryTag, false, true);
                log.error("could not move invalid delivery event to DLQ exception={}",
                        publishFailure.getClass().getSimpleName());
            }
            return;
        }

        int retryAttempt = retryAttempt(rabbitMessage.getMessageProperties());
        try {
            dispatchPendingRecipients(event);
            channel.basicAck(deliveryTag, false);
        } catch (Exception failure) {
            if (retryAttempt >= maxRetries) {
                try {
                    publisher.publishToDlq(rabbitMessage.getBody());
                    channel.basicAck(deliveryTag, false);
                    log.error("delivery event moved to DLQ messageId={} attempt={} exception={}",
                            event.messageId(), retryAttempt, failure.getClass().getSimpleName());
                } catch (Exception publishFailure) {
                    channel.basicNack(deliveryTag, false, true);
                    log.error("could not publish delivery event to DLQ messageId={} exception={}",
                            event.messageId(), publishFailure.getClass().getSimpleName());
                }
            } else {
                int nextAttempt = retryAttempt + 1;
                try {
                    publisher.publishRetry(rabbitMessage.getBody(), nextAttempt);
                    channel.basicAck(deliveryTag, false);
                    log.warn("delivery event scheduled for retry messageId={} attempt={}",
                            event.messageId(), nextAttempt);
                } catch (Exception publishFailure) {
                    channel.basicNack(deliveryTag, false, true);
                    log.error("could not schedule delivery retry messageId={} exception={}",
                            event.messageId(), publishFailure.getClass().getSimpleName());
                }
            }
        }
    }

    private void dispatchPendingRecipients(MessageCreatedEvent event) throws Exception {
        Optional<Message> message = messages.findById(event.messageId());
        if (message.isEmpty()) {
            log.warn("delivery event references missing message messageId={}", event.messageId());
            return;
        }
        OffsetDateTime expiresAt = message.get().getExpiresAt();
        if (expiresAt != null && !expiresAt.isAfter(OffsetDateTime.now())) {
            receiptService.markExpired(event.messageId());
            return;
        }

        for (MessageReceipt receipt : receipts.findByMessageIdAndStatus(event.messageId(), MessageStatus.PENDING)) {
            DeliveryPushEvent push = new DeliveryPushEvent(event.messageId(), receipt.getId().getUserId(),
                    event.chatId(), 0);
            String payload = mapper.writeValueAsString(push);
            var owners = presence.lookupInstances(receipt.getId().getUserId());
            if (owners.isEmpty()) {
                publisher.publishFanoutPush(payload);
            } else {
                for (String instanceId : owners.get()) {
                    publisher.publishTargetedPush(instanceId, payload);
                }
            }
        }
    }

    private int retryAttempt(MessageProperties properties) {
        Object value = properties.getHeaders().get("x-retry-attempt");
        return value instanceof Number number ? number.intValue() : 0;
    }
}
