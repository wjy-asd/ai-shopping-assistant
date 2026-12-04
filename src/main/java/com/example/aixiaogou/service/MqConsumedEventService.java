package com.example.aixiaogou.service;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.aixiaogou.entity.MqConsumedEventEntity;
import com.example.aixiaogou.mapper.MqConsumedEventMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 持久化 MQ 消费幂等记录；记录只在消费成功时随事务提交。 */
@Service
public class MqConsumedEventService {
    private final MqConsumedEventMapper mapper;
    public MqConsumedEventService(MqConsumedEventMapper mapper) { this.mapper = mapper; }

    @Transactional
    public boolean executeOnce(String eventId, String eventType, String consumerName, Runnable business) {
        MqConsumedEventEntity existing = mapper.selectOne(new LambdaQueryWrapper<MqConsumedEventEntity>()
                .eq(MqConsumedEventEntity::getEventId, eventId));
        if (existing != null && "SUCCESS".equals(existing.getStatus())) return false;
        try {
            MqConsumedEventEntity record = new MqConsumedEventEntity();
            record.setEventId(eventId); record.setEventType(eventType);
            record.setConsumerName(consumerName); record.setStatus("PROCESSING");
            record.setConsumedAt(LocalDateTime.now());
            mapper.insert(record);
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
        business.run();
        MqConsumedEventEntity success = new MqConsumedEventEntity();
        success.setStatus("SUCCESS"); success.setConsumedAt(LocalDateTime.now());
        mapper.update(success, new LambdaQueryWrapper<MqConsumedEventEntity>()
                .eq(MqConsumedEventEntity::getEventId, eventId));
        return true;
    }
}
