package com.example.aixiaogou.controller;

import java.time.LocalDateTime;
import com.example.aixiaogou.common.CurrentUserContext;
import com.example.aixiaogou.common.Result;
import com.example.aixiaogou.dto.AiToolAuditPage;
import com.example.aixiaogou.service.AiToolAuditQueryService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai-audit")
public class AiToolAuditController {
    private final AiToolAuditQueryService service;
    public AiToolAuditController(AiToolAuditQueryService service) { this.service = service; }

    @GetMapping
    public Result<AiToolAuditPage> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String toolName,
            @RequestParam(required = false) Boolean success,
            @RequestParam(required = false) String traceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        return Result.ok(service.page(CurrentUserContext.requireUserId(), page, size, toolName, success, traceId, from, to));
    }
}
