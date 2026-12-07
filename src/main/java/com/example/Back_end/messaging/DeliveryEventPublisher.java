package com.example.Back_end.messaging;

import com.example.Back_end.entity.OutboxEvent;

public interface DeliveryEventPublisher {
    void publishOutboxEvent(OutboxEvent event);

    void publishFanoutPush(String identifierPayload);

    void publishTargetedPush(String instanceId, String identifierPayload);

    void publishRetry(byte[] payload, int attempt);

    void publishToDlq(byte[] payload);
}
