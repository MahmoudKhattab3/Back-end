package com.example.Back_end.config;

import com.example.Back_end.presence.InstancePushQueue;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.core.Declarables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {
    public static final String EVENTS_EXCHANGE = "chat.events";
    public static final String DELIVERY_QUEUE = "chat.delivery.q";
    public static final String RETRY_EXCHANGE = "chat.retry";
    public static final String DLX_EXCHANGE = "chat.dlx";
    public static final String DLQ = "chat.delivery.dlq";
    public static final String PUSH_EXCHANGE = "chat.push";
    public static final String PUSH_FANOUT_EXCHANGE = "chat.push.fanout";

    @Bean
    Declarables chatRabbitTopology(InstancePushQueue instancePushQueue) {
        TopicExchange events = new TopicExchange(EVENTS_EXCHANGE, true, false);
        DirectExchange retry = new DirectExchange(RETRY_EXCHANGE, true, false);
        DirectExchange dlx = new DirectExchange(DLX_EXCHANGE, true, false);
        DirectExchange targetedPush = new DirectExchange(PUSH_EXCHANGE, true, false);
        FanoutExchange fanoutPush = new FanoutExchange(PUSH_FANOUT_EXCHANGE, true, false);

        Queue delivery = new Queue(DELIVERY_QUEUE, true);

        Queue retry5s = retryQueue("chat.delivery.retry.5s", 5_000);
        Queue retry30s = retryQueue("chat.delivery.retry.30s", 30_000);
        Queue retry5m = retryQueue("chat.delivery.retry.5m", 300_000);
        Queue dlq = new Queue(DLQ, true);

        return new Declarables(
                events, retry, dlx, targetedPush, fanoutPush,
                delivery, retry5s, retry30s, retry5m, dlq, instancePushQueue.getQueue(),
                BindingBuilder.bind(delivery).to(events).with("message.created"),
                BindingBuilder.bind(delivery).to(events).with("ack.notify"),
                BindingBuilder.bind(retry5s).to(retry).with("5s"),
                BindingBuilder.bind(retry30s).to(retry).with("30s"),
                BindingBuilder.bind(retry5m).to(retry).with("5m"),
                BindingBuilder.bind(dlq).to(dlx).with("delivery.dlq"),
                BindingBuilder.bind(instancePushQueue.getQueue()).to(targetedPush).with(instancePushQueue.getInstanceId()),
                BindingBuilder.bind(instancePushQueue.getQueue()).to(fanoutPush));
    }

    private Queue retryQueue(String name, int ttl) {
        java.util.Map<String, Object> args = new java.util.HashMap<>();
        args.put("x-message-ttl", ttl);
        args.put("x-dead-letter-exchange", EVENTS_EXCHANGE);
        args.put("x-dead-letter-routing-key", "message.created");
        return new Queue(name, true, false, false, args);
    }
}
