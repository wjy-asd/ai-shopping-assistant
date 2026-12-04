package com.example.aixiaogou.mq;

import com.example.aixiaogou.entity.OrderEventOutboxEntity;
import com.example.aixiaogou.observability.ObservabilityMetrics;
import com.example.aixiaogou.service.OrderEventOutboxService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OrderEventOutboxPublisherTest {
    private final OrderEventOutboxService service = mock(OrderEventOutboxService.class);
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final OrderEventOutboxPublisher publisher = new OrderEventOutboxPublisher(
            service, rabbit, new ObservabilityMetrics(new SimpleMeterRegistry()),
            "exchange", "routing", 10, 30, 1000);

    @Test
    void ackMarksOutboxSent() throws Exception {
        OrderEventOutboxEntity candidate = row(1L);
        when(service.findDue(any(), eq(10))).thenReturn(List.of(candidate));
        when(service.claim(eq(1L), any(), any())).thenReturn(candidate);
        doAnswer(invocation -> {
            CorrelationData data = invocation.getArgument(4);
            data.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbit).convertAndSend(anyString(), anyString(), anyString(), any(), any(CorrelationData.class));
        publisher.publishOnce();
        verify(service).markSent(eq(1L), any());
        verify(service, never()).markFailure(anyLong(), anyString(), any());
    }

    @Test
    void nackSchedulesRetryAndDoesNotMarkSent() {
        OrderEventOutboxEntity candidate = row(2L);
        when(service.findDue(any(), eq(10))).thenReturn(List.of(candidate));
        when(service.claim(eq(2L), any(), any())).thenReturn(candidate);
        doAnswer(invocation -> {
            CorrelationData data = invocation.getArgument(4);
            data.getFuture().complete(new CorrelationData.Confirm(false, "rejected"));
            return null;
        }).when(rabbit).convertAndSend(anyString(), anyString(), anyString(), any(), any(CorrelationData.class));
        publisher.publishOnce();
        verify(service).markFailure(eq(2L), anyString(), any());
        verify(service, never()).markSent(anyLong(), any());
    }

    private OrderEventOutboxEntity row(Long id) {
        OrderEventOutboxEntity row = new OrderEventOutboxEntity();
        row.setId(id); row.setEventId("evt-" + id); row.setPayload("{}");
        row.setStatus("PENDING"); row.setNextRetryAt(LocalDateTime.now());
        return row;
    }
}
