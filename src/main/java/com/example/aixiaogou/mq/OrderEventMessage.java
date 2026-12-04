package com.example.aixiaogou.mq;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderEventMessage(String eventId, String orderNo, Long userId,
                                BigDecimal totalAmount, LocalDateTime occurredAt, String traceId) {
    public OrderEventMessage(String eventId, String orderNo, Long userId,
                             BigDecimal totalAmount, LocalDateTime occurredAt) {
        this(eventId, orderNo, userId, totalAmount, occurredAt, null);
    }
}
