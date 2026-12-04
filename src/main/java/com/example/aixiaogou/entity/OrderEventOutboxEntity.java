package com.example.aixiaogou.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

@TableName("order_event_outbox")
public class OrderEventOutboxEntity {
    @TableId(type = IdType.AUTO) private Long id;
    private String eventId;
    private String eventType;
    private Integer eventVersion;
    private String payload;
    private String status;
    private Integer retryCount;
    private LocalDateTime nextRetryAt;
    private LocalDateTime lockedUntil;
    private String lastError;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime publishedAt;
    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getEventId() { return eventId; }
    public void setEventId(String v) { eventId = v; }
    public String getEventType() { return eventType; }
    public void setEventType(String v) { eventType = v; }
    public Integer getEventVersion() { return eventVersion; }
    public void setEventVersion(Integer v) { eventVersion = v; }
    public String getPayload() { return payload; }
    public void setPayload(String v) { payload = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public Integer getRetryCount() { return retryCount; }
    public void setRetryCount(Integer v) { retryCount = v; }
    public LocalDateTime getNextRetryAt() { return nextRetryAt; }
    public void setNextRetryAt(LocalDateTime v) { nextRetryAt = v; }
    public LocalDateTime getLockedUntil() { return lockedUntil; }
    public void setLockedUntil(LocalDateTime v) { lockedUntil = v; }
    public String getLastError() { return lastError; }
    public void setLastError(String v) { lastError = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime v) { updatedAt = v; }
    public LocalDateTime getPublishedAt() { return publishedAt; }
    public void setPublishedAt(LocalDateTime v) { publishedAt = v; }
}
