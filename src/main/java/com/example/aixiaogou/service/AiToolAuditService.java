package com.example.aixiaogou.service;

import java.time.LocalDateTime;
import com.example.aixiaogou.entity.AiToolAuditEntity;
import com.example.aixiaogou.mapper.AiToolAuditMapper;
import org.springframework.stereotype.Service;

/** AI Tool 审计持久化；调用方应隔离审计故障与主营业务。 */
@Service
public class AiToolAuditService {
    private final AiToolAuditMapper mapper;
    public AiToolAuditService(AiToolAuditMapper mapper) { this.mapper = mapper; }

    public void record(String traceId, Long userId, String memoryId, String toolName,
                       String inputSummary, String resultSummary, boolean success, long durationMs) {
        AiToolAuditEntity audit = new AiToolAuditEntity();
        audit.setTraceId(traceId); audit.setUserId(userId); audit.setMemoryId(memoryId);
        audit.setToolName(toolName); audit.setInputSummary(inputSummary);
        audit.setResultSummary(resultSummary); audit.setSuccess(success);
        audit.setDurationMs(durationMs); audit.setCreatedAt(LocalDateTime.now());
        mapper.insert(audit);
    }
}
