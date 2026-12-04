package com.example.aixiaogou.service;

import java.time.LocalDateTime;
import java.util.List;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.aixiaogou.dto.AiToolAuditPage;
import com.example.aixiaogou.entity.AiToolAuditEntity;
import com.example.aixiaogou.mapper.AiToolAuditMapper;
import org.springframework.stereotype.Service;

/** 普通用户只能查询自己的 Tool 审计记录。 */
@Service
public class AiToolAuditQueryService {
    private final AiToolAuditMapper mapper;
    public AiToolAuditQueryService(AiToolAuditMapper mapper) { this.mapper = mapper; }

    public AiToolAuditPage page(long userId, int page, int size, String toolName,
                                Boolean success, String traceId, LocalDateTime from, LocalDateTime to) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 100);
        LambdaQueryWrapper<AiToolAuditEntity> query = new LambdaQueryWrapper<AiToolAuditEntity>()
                .eq(AiToolAuditEntity::getUserId, userId)
                .eq(toolName != null && !toolName.isBlank(), AiToolAuditEntity::getToolName, toolName)
                .eq(success != null, AiToolAuditEntity::getSuccess, success)
                .eq(traceId != null && !traceId.isBlank(), AiToolAuditEntity::getTraceId, traceId)
                .ge(from != null, AiToolAuditEntity::getCreatedAt, from)
                .le(to != null, AiToolAuditEntity::getCreatedAt, to)
                .orderByDesc(AiToolAuditEntity::getCreatedAt);
        long total = mapper.selectCount(query);
        long offset = (long) (safePage - 1) * safeSize;
        query.last("LIMIT " + offset + "," + safeSize);
        List<AiToolAuditPage.AiToolAuditItem> records = mapper.selectList(query).stream()
                .map(this::toItem).toList();
        return new AiToolAuditPage(safePage, safeSize, total, records);
    }

    private AiToolAuditPage.AiToolAuditItem toItem(AiToolAuditEntity item) {
        return new AiToolAuditPage.AiToolAuditItem(item.getId(), item.getTraceId(), item.getMemoryId(),
                item.getToolName(), item.getInputSummary(), item.getResultSummary(), item.getSuccess(),
                item.getDurationMs(), item.getCreatedAt());
    }
}
