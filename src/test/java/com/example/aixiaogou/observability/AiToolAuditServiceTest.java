package com.example.aixiaogou.observability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.example.aixiaogou.entity.AiToolAuditEntity;
import com.example.aixiaogou.mapper.AiToolAuditMapper;
import com.example.aixiaogou.service.AiToolAuditService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AiToolAuditServiceTest {
    @Test
    void persistsTraceOutcomeAndDuration() {
        AiToolAuditMapper mapper = mock(AiToolAuditMapper.class);
        new AiToolAuditService(mapper).record("trace-1", 7L, "7:chat-1", "searchProduct",
                "keyword=鞋", "2 items", true, 18L);
        ArgumentCaptor<AiToolAuditEntity> captor = ArgumentCaptor.forClass(AiToolAuditEntity.class);
        verify(mapper).insert(captor.capture());
        assertEquals("trace-1", captor.getValue().getTraceId());
        assertEquals(7L, captor.getValue().getUserId());
        assertEquals(18L, captor.getValue().getDurationMs());
        assertEquals(true, captor.getValue().getSuccess());
    }

    @Test
    void auditWriterFailureCanBeHandledByCallerWithoutBusinessCoupling() {
        AiToolAuditMapper mapper = mock(AiToolAuditMapper.class);
        doThrow(new IllegalStateException("database unavailable")).when(mapper).insert(any(AiToolAuditEntity.class));
        AiToolAuditService service = new AiToolAuditService(mapper);
        try { service.record("trace-2", 7L, null, "checkout", "confirmed=true", "", false, 3L); }
        catch (RuntimeException ignored) { /* aspect isolates this failure */ }
        verify(mapper).insert(any(AiToolAuditEntity.class));
    }
}
