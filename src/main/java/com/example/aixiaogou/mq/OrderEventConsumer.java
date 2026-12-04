package com.example.aixiaogou.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.aixiaogou.service.MqConsumedEventService;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "mq.enabled", havingValue = "true")
public class OrderEventConsumer {
    private static final Logger log = LoggerFactory.getLogger(OrderEventConsumer.class);
    private final ObjectMapper objectMapper;
    private final MqConsumedEventService consumedEventService;
    private final Set<String> fallbackProcessedEventIds = ConcurrentHashMap.newKeySet();
    public OrderEventConsumer(ObjectMapper objectMapper) { this(objectMapper, null); }
    @Autowired
    public OrderEventConsumer(ObjectMapper objectMapper, MqConsumedEventService consumedEventService) {
        this.objectMapper = objectMapper; this.consumedEventService = consumedEventService;
    }
    @RabbitListener(queues = "${mq.queue}")
    public void consume(String payload) throws Exception {
        OrderEventMessage event = objectMapper.readValue(payload, OrderEventMessage.class);
        Runnable audit = () -> log.info("Order audit event received: traceId={}, eventId={}, orderNo={}, userId={}",
                event.traceId(), event.eventId(), event.orderNo(), event.userId());
        if (consumedEventService == null) {
            if (fallbackProcessedEventIds.add(event.eventId())) audit.run();
            return;
        }
        consumedEventService.executeOnce(event.eventId(), "ORDER_CREATED", "order-event-audit", audit);
    }
}
