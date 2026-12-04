package com.example.aixiaogou.dto;

import java.time.LocalDateTime;
import java.util.List;

public record AiToolAuditPage(long page, long size, long total, List<AiToolAuditItem> records) {
    public record AiToolAuditItem(Long id, String traceId, String memoryId, String toolName,
                                  String inputSummary, String resultSummary, Boolean success,
                                  Long durationMs, LocalDateTime createdAt) {}
}
