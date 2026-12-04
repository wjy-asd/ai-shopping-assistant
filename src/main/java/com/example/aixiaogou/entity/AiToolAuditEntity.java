package com.example.aixiaogou.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("ai_tool_audit")
public class AiToolAuditEntity {
    @TableId(type = IdType.AUTO) private Long id;
    private String traceId;
    private Long userId;
    private String memoryId;
    private String toolName;
    private String inputSummary;
    private String resultSummary;
    private Boolean success;
    private Long durationMs;
    private LocalDateTime createdAt;
    public Long getId() { return id; }
    public void setId(Long value) { id = value; }
    public String getTraceId() { return traceId; }
    public void setTraceId(String value) { traceId = value; }
    public Long getUserId() { return userId; }
    public void setUserId(Long value) { userId = value; }
    public String getMemoryId() { return memoryId; }
    public void setMemoryId(String value) { memoryId = value; }
    public String getToolName() { return toolName; }
    public void setToolName(String value) { toolName = value; }
    public String getInputSummary() { return inputSummary; }
    public void setInputSummary(String value) { inputSummary = value; }
    public String getResultSummary() { return resultSummary; }
    public void setResultSummary(String value) { resultSummary = value; }
    public Boolean getSuccess() { return success; }
    public void setSuccess(Boolean value) { success = value; }
    public Long getDurationMs() { return durationMs; }
    public void setDurationMs(Long value) { durationMs = value; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime value) { createdAt = value; }
}
