package com.example.aixiaogou.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("mq_consumed_event")
public class MqConsumedEventEntity {
    @TableId(type = IdType.AUTO) private Long id;
    private String eventId;
    private String eventType;
    private String consumerName;
    private String status;
    private LocalDateTime consumedAt;
    public Long getId() { return id; }
    public void setId(Long value) { id = value; }
    public String getEventId() { return eventId; }
    public void setEventId(String value) { eventId = value; }
    public String getEventType() { return eventType; }
    public void setEventType(String value) { eventType = value; }
    public String getConsumerName() { return consumerName; }
    public void setConsumerName(String value) { consumerName = value; }
    public String getStatus() { return status; }
    public void setStatus(String value) { status = value; }
    public LocalDateTime getConsumedAt() { return consumedAt; }
    public void setConsumedAt(LocalDateTime value) { consumedAt = value; }
}
