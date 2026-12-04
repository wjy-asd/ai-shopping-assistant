package com.example.aixiaogou.mq;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import com.fasterxml.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import org.junit.jupiter.api.Test;

class OrderEventMessagingTest {
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    @Test
    void consumerIgnoresDuplicateEventId() throws Exception {
        OrderEventConsumer consumer = new OrderEventConsumer(mapper);
        String message = mapper.writeValueAsString(new OrderEventMessage(
                "evt-1", "ORD-1", 1L, BigDecimal.TEN, LocalDateTime.now()));
        assertDoesNotThrow(() -> consumer.consume(message));
        assertDoesNotThrow(() -> consumer.consume(message));
    }

}
