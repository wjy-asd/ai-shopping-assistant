package com.example.aixiaogou.mq;

import com.example.aixiaogou.observability.ObservabilityMetrics;
import com.example.aixiaogou.entity.OrderEventOutboxEntity;
import com.example.aixiaogou.service.OrderEventOutboxService;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "mq.enabled", havingValue = "true")
public class OrderEventOutboxPublisher {
    private final OrderEventOutboxService service;
    private final RabbitTemplate rabbitTemplate;
    private final ObservabilityMetrics metrics;
    private final String exchange;
    private final String routingKey;
    private final int batchSize;
    private final int lockSeconds;
    private final long confirmTimeoutMs;

    public OrderEventOutboxPublisher(OrderEventOutboxService service, RabbitTemplate rabbitTemplate,
                                     ObservabilityMetrics metrics,
                                     @Value("${mq.exchange}") String exchange,
                                     @Value("${mq.routing-key}") String routingKey,
                                     @Value("${mq.outbox.batch-size:20}") int batchSize,
                                     @Value("${mq.outbox.lock-seconds:30}") int lockSeconds,
                                     @Value("${mq.outbox.confirm-timeout-ms:5000}") long confirmTimeoutMs) {
        this.service = service; this.rabbitTemplate = rabbitTemplate; this.metrics = metrics;
        this.exchange = exchange; this.routingKey = routingKey; this.batchSize = batchSize;
        this.lockSeconds = lockSeconds; this.confirmTimeoutMs = confirmTimeoutMs;
    }

    @Scheduled(fixedDelayString = "${mq.outbox.poll-ms:1000}")
    public void publishOnce() {
        LocalDateTime now = LocalDateTime.now();
        List<OrderEventOutboxEntity> rows = service.findDue(now, batchSize);
        for (OrderEventOutboxEntity candidate : rows) {
            OrderEventOutboxEntity row = service.claim(candidate.getId(), now, now.plusSeconds(lockSeconds));
            if (row == null) continue;
            try {
                CorrelationData correlation = new CorrelationData(row.getEventId());
                rabbitTemplate.convertAndSend(exchange, routingKey, row.getPayload(),
                        message -> persistent(message), correlation);
                CorrelationData.Confirm confirm = correlation.getFuture().get(confirmTimeoutMs, TimeUnit.MILLISECONDS);
                if (confirm == null || !confirm.isAck()) throw new IllegalStateException("RabbitMQ publisher confirm rejected");
                if (correlation.getReturned() != null) throw new IllegalStateException("RabbitMQ message returned");
                service.markSent(row.getId(), LocalDateTime.now());
                metrics.outboxPublished(true);
            } catch (Exception e) {
                boolean dead = service.markFailure(row.getId(), e.getClass().getSimpleName(), LocalDateTime.now());
                metrics.outboxPublished(false);
                if (dead) metrics.outboxDead(); else metrics.outboxRetry();
            }
        }
    }

    private Message persistent(Message message) {
        message.getMessageProperties().setDeliveryMode(org.springframework.amqp.core.MessageDeliveryMode.PERSISTENT);
        return message;
    }
}
