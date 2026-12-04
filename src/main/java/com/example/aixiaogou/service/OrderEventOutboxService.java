package com.example.aixiaogou.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.aixiaogou.entity.OrderEventOutboxEntity;
import com.example.aixiaogou.mapper.OrderEventOutboxMapper;
import com.example.aixiaogou.mq.OrderEventMessage;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class OrderEventOutboxService {
    public static final String PENDING = "PENDING";
    public static final String SENDING = "SENDING";
    public static final String FAILED = "FAILED";
    public static final String SENT = "SENT";
    public static final String DEAD = "DEAD";
    private final OrderEventOutboxMapper mapper;
    private final ObjectMapper objectMapper;
    private final int maxRetries;

    public OrderEventOutboxService(OrderEventOutboxMapper mapper, ObjectMapper objectMapper,
                                   @Value("${mq.outbox.max-retries:5}") int maxRetries) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
        this.maxRetries = maxRetries;
    }

    /** Must be called inside the checkout transaction. */
    public void appendOrderCreated(String orderNo, Long userId, BigDecimal amount,
                                   LocalDateTime occurredAt, String traceId) {
        try {
            LocalDateTime now = LocalDateTime.now();
            OrderEventOutboxEntity row = new OrderEventOutboxEntity();
            row.setEventId(orderNo);
            row.setEventType("order.created");
            row.setEventVersion(1);
            row.setPayload(objectMapper.writeValueAsString(new OrderEventMessage(
                    orderNo, orderNo, userId, amount, occurredAt, traceId)));
            row.setStatus(PENDING);
            row.setRetryCount(0);
            row.setNextRetryAt(now);
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            mapper.insert(row);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("订单事件序列化失败", e);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OrderEventOutboxEntity claim(Long id, LocalDateTime now, LocalDateTime lockedUntil) {
        OrderEventOutboxEntity row = mapper.selectById(id);
        if (row == null || SENT.equals(row.getStatus()) || DEAD.equals(row.getStatus())
                || (row.getLockedUntil() != null && row.getLockedUntil().isAfter(now))
                || (FAILED.equals(row.getStatus()) && row.getNextRetryAt().isAfter(now))) return null;
        row.setStatus(SENDING); row.setLockedUntil(lockedUntil); row.setUpdatedAt(now);
        mapper.updateById(row);
        return row;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markSent(Long id, LocalDateTime now) {
        OrderEventOutboxEntity row = mapper.selectById(id);
        if (row == null || SENT.equals(row.getStatus())) return;
        row.setStatus(SENT); row.setLockedUntil(null); row.setPublishedAt(now); row.setUpdatedAt(now);
        mapper.updateById(row);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean markFailure(Long id, String error, LocalDateTime now) {
        OrderEventOutboxEntity row = mapper.selectById(id);
        if (row == null || SENT.equals(row.getStatus())) return false;
        int retries = row.getRetryCount() == null ? 0 : row.getRetryCount();
        retries++;
        row.setRetryCount(retries);
        row.setStatus(retries >= maxRetries ? DEAD : FAILED);
        row.setNextRetryAt(now.plusSeconds(Math.min(60, 1L << Math.min(retries, 6))));
        row.setLockedUntil(null);
        row.setLastError(error == null ? "unknown" : error.substring(0, Math.min(1000, error.length())));
        row.setUpdatedAt(now);
        mapper.updateById(row);
        return DEAD.equals(row.getStatus());
    }

    public List<OrderEventOutboxEntity> findDue(LocalDateTime now, int limit) {
        return mapper.findDue(now, limit);
    }

    public long countPending() {
        return mapper.selectCount(new LambdaQueryWrapper<OrderEventOutboxEntity>()
                .in(OrderEventOutboxEntity::getStatus, PENDING, FAILED, SENDING));
    }
}
