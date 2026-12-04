package com.example.aixiaogou.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.aixiaogou.entity.OrderEventOutboxEntity;
import org.apache.ibatis.annotations.Select;
import java.time.LocalDateTime;
import java.util.List;

public interface OrderEventOutboxMapper extends BaseMapper<OrderEventOutboxEntity> {
    @Select("SELECT * FROM order_event_outbox WHERE status IN ('PENDING','FAILED','SENDING') " +
            "AND status <> 'DEAD' AND status <> 'SENT' " +
            "AND (locked_until IS NULL OR locked_until < #{now}) " +
            "AND (status = 'PENDING' OR status = 'SENDING' OR next_retry_at <= #{now}) " +
            "ORDER BY id LIMIT #{limit}")
    List<OrderEventOutboxEntity> findDue(LocalDateTime now, int limit);
}
