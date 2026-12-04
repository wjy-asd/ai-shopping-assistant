package com.example.aixiaogou.mq;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.example.aixiaogou.mapper.MqConsumedEventMapper;
import com.example.aixiaogou.entity.MqConsumedEventEntity;
import com.example.aixiaogou.service.MqConsumedEventService;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

class MqConsumedEventServiceTest {
    @Test
    void firstEventRunsBusinessAndPersistsSuccess() {
        MqConsumedEventMapper mapper = mock(MqConsumedEventMapper.class);
        when(mapper.selectOne(any(Wrapper.class))).thenReturn(null);
        MqConsumedEventService service = new MqConsumedEventService(mapper);
        Runnable business = mock(Runnable.class);
        assertTrue(service.executeOnce("evt-1", "ORDER_CREATED", "audit", business));
        verify(business).run();
        verify(mapper).insert(any(MqConsumedEventEntity.class));
        verify(mapper).update(any(), any(Wrapper.class));
    }

    @Test
    void completedEventIsIgnoredAfterRestart() {
        MqConsumedEventMapper mapper = mock(MqConsumedEventMapper.class);
        var existing = new com.example.aixiaogou.entity.MqConsumedEventEntity();
        existing.setStatus("SUCCESS");
        when(mapper.selectOne(any(Wrapper.class))).thenReturn(existing);
        MqConsumedEventService service = new MqConsumedEventService(mapper);
        Runnable business = mock(Runnable.class);
        assertFalse(service.executeOnce("evt-1", "ORDER_CREATED", "audit", business));
        verifyNoInteractions(business);
    }

    @Test
    void concurrentClaimLosesWithoutRunningBusinessTwice() {
        MqConsumedEventMapper mapper = mock(MqConsumedEventMapper.class);
        when(mapper.selectOne(any(Wrapper.class))).thenReturn(null);
        when(mapper.insert(any(MqConsumedEventEntity.class))).thenThrow(new DuplicateKeyException("duplicate event"));
        MqConsumedEventService service = new MqConsumedEventService(mapper);
        Runnable business = mock(Runnable.class);
        assertFalse(service.executeOnce("evt-1", "ORDER_CREATED", "audit", business));
        verifyNoInteractions(business);
    }
}
