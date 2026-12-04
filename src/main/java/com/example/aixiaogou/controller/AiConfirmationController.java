package com.example.aixiaogou.controller;

import java.util.UUID;

import com.example.aixiaogou.common.CurrentUserContext;
import com.example.aixiaogou.common.Result;
import com.example.aixiaogou.dto.ConfirmationExecuteRequest;
import com.example.aixiaogou.dto.ConfirmationExecutionResult;
import com.example.aixiaogou.service.AiConfirmationChallengeService;
import com.example.aixiaogou.service.AiTransactionConfirmationService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai/confirmations")
public class AiConfirmationController {
    private final AiTransactionConfirmationService transactionService;
    private final AiConfirmationChallengeService challengeService;

    public AiConfirmationController(AiTransactionConfirmationService transactionService,
                                    AiConfirmationChallengeService challengeService) {
        this.transactionService = transactionService;
        this.challengeService = challengeService;
    }

    @PostMapping("/{challengeId}/execute")
    public Result<ConfirmationExecutionResult> execute(@PathVariable String challengeId,
                                                       @RequestBody ConfirmationExecuteRequest request,
                                                       HttpServletResponse response) {
        noStore(response);
        long userId = CurrentUserContext.requireUserId();
        String requestId = UUID.randomUUID().toString();
        return Result.ok(transactionService.execute(challengeId, userId,
                normalizeMemoryId(request.memoryId()), request.nonce(), requestId));
    }

    @PostMapping("/{challengeId}/reject")
    public Result<Void> reject(@PathVariable String challengeId,
                               @RequestBody ConfirmationExecuteRequest request,
                               HttpServletResponse response) {
        noStore(response);
        long userId = CurrentUserContext.requireUserId();
        challengeService.reject(challengeId, userId, normalizeMemoryId(request.memoryId()),
                request.nonce(), UUID.randomUUID().toString());
        return Result.ok();
    }

    private String normalizeMemoryId(String value) {
        return value == null || value.isBlank() ? "default" : value.trim();
    }

    private void noStore(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
    }
}
