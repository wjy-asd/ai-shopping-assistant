package com.example.aixiaogou.service;

import com.example.aixiaogou.entity.OrderEventOutboxEntity;
import com.example.aixiaogou.mapper.OrderEventOutboxMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderEventOutboxServiceTest {
    private final OrderEventOutboxMapper mapper = mock(OrderEventOutboxMapper.class);
    private final OrderEventOutboxService service = new OrderEventOutboxService(
            mapper, new ObjectMapper().findAndRegisterModules(), 2);

    @Test
    void appendStoresStructuredPendingEvent() {
        service.appendOrderCreated("ORD-1", 7L, BigDecimal.TEN, LocalDateTime.now(), "trace-1");
        ArgumentCaptor<OrderEventOutboxEntity> captor = ArgumentCaptor.forClass(OrderEventOutboxEntity.class);
        verify(mapper).insert(captor.capture());
        OrderEventOutboxEntity row = captor.getValue();
        assertEquals("ORD-1", row.getEventId());
        assertEquals("PENDING", row.getStatus());
        assertTrue(row.getPayload().contains("ORD-1"));
        assertTrue(row.getPayload().contains("trace-1"));
    }

    @Test
    void failureEventuallyMovesEventToDeadWithoutDeletingIt() {
        OrderEventOutboxEntity row = new OrderEventOutboxEntity();
        row.setId(1L); row.setStatus("SENDING"); row.setRetryCount(1);
        row.setNextRetryAt(LocalDateTime.now());
        when(mapper.selectById(1L)).thenReturn(row);
        assertTrue(service.markFailure(1L, "broker rejected", LocalDateTime.now()));
        assertEquals("DEAD", row.getStatus());
        verify(mapper).updateById(row);
    }

    @Test
    void sentEventIsNotChangedByLateFailure() {
        OrderEventOutboxEntity row = new OrderEventOutboxEntity();
        row.setId(2L); row.setStatus("SENT");
        when(mapper.selectById(2L)).thenReturn(row);
        assertFalse(service.markFailure(2L, "late timeout", LocalDateTime.now()));
        verify(mapper, never()).updateById(any(OrderEventOutboxEntity.class));
    }
}
