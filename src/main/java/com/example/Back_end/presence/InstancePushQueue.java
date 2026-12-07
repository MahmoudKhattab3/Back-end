package com.example.Back_end.presence;

import com.example.Back_end.config.InstanceIdProvider;
import java.util.HashMap;
import java.util.Map;
import org.springframework.amqp.core.Queue;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class InstancePushQueue {
    private final String instanceId;
    private final Queue queue;

    public InstancePushQueue(
            InstanceIdProvider instanceIdProvider,
            @Value("${app.rabbit.push-queue-expiry-ms:60000}") int queueExpiryMs,
            @Value("${app.rabbit.push-message-ttl-ms:60000}") int messageTtlMs) {
        this.instanceId = instanceIdProvider.getInstanceId();
        Map<String, Object> arguments = new HashMap<>();
        arguments.put("x-expires", Math.max(1_000, queueExpiryMs));
        arguments.put("x-message-ttl", Math.max(1_000, messageTtlMs));
        this.queue = new Queue("chat.push." + instanceId, false, true, true, arguments);
    }

    public String getInstanceId() {
        return instanceId;
    }

    public String getName() {
        return queue.getName();
    }

    public Queue getQueue() {
        return queue;
    }
}
