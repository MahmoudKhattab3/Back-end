package com.example.Back_end.messaging;

import com.example.Back_end.config.RabbitConfig;
import com.example.Back_end.entity.OutboxEvent;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RabbitDeliveryEventPublisher implements DeliveryEventPublisher {
    private final RabbitTemplate rabbit;
    private final long confirmTimeoutMs;

    public RabbitDeliveryEventPublisher(
            RabbitTemplate rabbit,
            @Value("${app.rabbit.confirm-timeout-ms:5000}") long confirmTimeoutMs) {
        this.rabbit = rabbit;
        this.confirmTimeoutMs = confirmTimeoutMs;
    }

    @Override
    public void publishOutboxEvent(OutboxEvent event) {
        String routingKey = switch (event.getEventType()) {
            case "MESSAGE_CREATED" -> "message.created";
            case "ACK_NOTIFY" -> "ack.notify";
            default -> throw new IllegalArgumentException("Unsupported outbox event type: " + event.getEventType());
        };
        Message message = MessageBuilder.withBody(event.getPayload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
        publish(RabbitConfig.EVENTS_EXCHANGE, routingKey, message, true);
    }

    @Override
    public void publishFanoutPush(String identifierPayload) {
        Message message = MessageBuilder.withBody(identifierPayload.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setDeliveryMode(MessageDeliveryMode.NON_PERSISTENT)
                .build();
        // Fanout messages with no bound instance queue are intentionally safe to lose.
        publish(RabbitConfig.PUSH_FANOUT_EXCHANGE, "", message, false);
    }

    @Override
    public void publishTargetedPush(String instanceId, String identifierPayload) {
        Message message = MessageBuilder.withBody(identifierPayload.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setDeliveryMode(MessageDeliveryMode.NON_PERSISTENT)
                .build();
        // A stale connection owner may leave no queue to route to; PostgreSQL stays pending.
        publish(RabbitConfig.PUSH_EXCHANGE, instanceId, message, false);
    }

    @Override
    public void publishRetry(byte[] payload, int attempt) {
        String routingKey = switch (attempt) {
            case 1 -> "5s";
            case 2 -> "30s";
            default -> "5m";
        };
        Message message = MessageBuilder.withBody(payload)
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setHeader("x-retry-attempt", attempt)
                .build();
        publish(RabbitConfig.RETRY_EXCHANGE, routingKey, message, true);
    }

    @Override
    public void publishToDlq(byte[] payload) {
        Message message = MessageBuilder.withBody(payload)
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
        publish(RabbitConfig.DLX_EXCHANGE, "delivery.dlq", message, true);
    }

    private void publish(String exchange, String routingKey, Message message, boolean mustRoute) {
        CorrelationData correlation = new CorrelationData(UUID.randomUUID().toString());
        rabbit.send(exchange, routingKey, message, correlation);
        try {
            CorrelationData.Confirm confirm = correlation.getFuture().get(confirmTimeoutMs, TimeUnit.MILLISECONDS);
            if (!confirm.isAck()) {
                throw new IllegalStateException("RabbitMQ did not confirm publish: " + confirm.getReason());
            }
            if (mustRoute && correlation.getReturned() != null) {
                throw new IllegalStateException("RabbitMQ returned an unroutable delivery event");
            }
        } catch (Exception exception) {
            if (exception instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("RabbitMQ publish confirmation failed", exception);
        }
    }
}
