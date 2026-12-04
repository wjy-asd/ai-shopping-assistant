package com.example.aixiaogou.controller;

import com.example.aixiaogou.ai.Assistant;
import com.example.aixiaogou.ai.SeparateChatAssistant;
import com.example.aixiaogou.ai.PromptAssistant;
import com.example.aixiaogou.ai.RagAssistant;
import com.example.aixiaogou.common.Result;
import com.example.aixiaogou.common.CurrentUserContext;
import com.example.aixiaogou.common.DecorativeEmojiSanitizer;
import com.example.aixiaogou.common.PlanningConstraintContext;
import com.example.aixiaogou.observability.AiToolExecutionContext;
import com.example.aixiaogou.ai.ProductSearchPreflight;
import com.example.aixiaogou.service.ProductService;
import com.example.aixiaogou.service.AiConfirmationChallengeService;
import com.example.aixiaogou.service.AiChatRequestContextService;
import com.example.aixiaogou.dto.AiChatResponse;
import com.example.aixiaogou.dto.ConfirmationView;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 对话接口（前端 Chat 页 / 任务书各任务验收入口）。
 */
@RestController
@RequestMapping("/xiaogou")
public class ChatController {

    private final Assistant assistant;
    private final SeparateChatAssistant SeparateChatAssistant;
    private final PromptAssistant promptAssistant;
    private final RagAssistant ragAssistant;
    private final ProductService productService;
    private final AiConfirmationChallengeService confirmationChallengeService;
    private final AiChatRequestContextService aiChatRequestContextService;

    public ChatController(Assistant assistant,
                          SeparateChatAssistant SeparateChatAssistant,
                          PromptAssistant promptAssistant,
                          RagAssistant ragAssistant,
                          ProductService productService,
                          AiConfirmationChallengeService confirmationChallengeService,
                          AiChatRequestContextService aiChatRequestContextService) {
        this.assistant = assistant;
        this.SeparateChatAssistant = SeparateChatAssistant;
        this.promptAssistant = promptAssistant;
        this.ragAssistant = ragAssistant;
        this.productService = productService;
        this.confirmationChallengeService = confirmationChallengeService;
        this.aiChatRequestContextService = aiChatRequestContextService;
    }

    public record ChatRequest(String memoryId, String message, Long userId) {
    }

    /** 任务2：基础 AIService 对话（无记忆） */
    @PostMapping("/basic/chat")
    public Result<String> basicChat(@RequestBody ChatRequest req) {
        return Result.ok(DecorativeEmojiSanitizer.clean(assistant.chat(req.message())));
    }

    /** 任务3/4：带多轮记忆与会话隔离的客服对话（前端主接口） */
    @PostMapping("/chat")
    public Result<AiChatResponse> chat(@RequestBody ChatRequest req, HttpServletResponse httpResponse) {
        httpResponse.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        httpResponse.setHeader("Pragma", "no-cache");
        String memoryId = req.memoryId() == null || req.memoryId().isBlank()
                ? "default" : req.memoryId();
        String requestId = UUID.randomUUID().toString();
        return withUserMemory(memoryId, req.message(), requestId, () -> {
            try {
                ProductSearchPreflight.detect(req.message())
                        .map(productService::search)
                        .ifPresent(AiToolExecutionContext::recordSearchCandidates);
                String response = SeparateChatAssistant.chat(CurrentUserContext.memoryKey(memoryId), req.message());
                String message = DecorativeEmojiSanitizer.clean(AiToolExecutionContext.fallbackResponse(response));
                ConfirmationView confirmation = confirmationChallengeService.takeIssuedView(
                        CurrentUserContext.requireUserId(), memoryId, requestId);
                return Result.ok(new AiChatResponse(message, confirmation));
            } finally {
                AiToolExecutionContext.clear();
            }
        });
    }

    /** 任务6：提示词模板工程对话 */
    @PostMapping("/prompt/chat")
    public Result<String> promptChat(@RequestBody ChatRequest req) {
        String memoryId = req.memoryId() == null || req.memoryId().isBlank()
                ? "prompt" : req.memoryId();
        return withUserMemory(memoryId, req.message(), UUID.randomUUID().toString(), () -> Result.ok(
                DecorativeEmojiSanitizer.clean(
                        promptAssistant.chat(CurrentUserContext.memoryKey(memoryId), req.message()))));
    }

    /** RAG 增强对话（基于商品知识库检索） */
    @PostMapping("/rag")
    public Result<String> rag(@RequestBody ChatRequest req) {
        return Result.ok(DecorativeEmojiSanitizer.clean(ragAssistant.chat(req.message())));
    }

    private <T> T withUser(java.util.function.Supplier<T> action) {
        CurrentUserContext.requireUserId();
        return action.get();
    }

    private <T> T withUserMemory(String memoryId, String message, String requestId,
                                 java.util.function.Supplier<T> action) {
        long userId = CurrentUserContext.requireUserId();
        AiChatRequestContextService.Context requestContext =
                aiChatRequestContextService.open(userId, memoryId, requestId);
        CurrentUserContext.setMemoryId(memoryId);
        CurrentUserContext.setRequestId(requestId);
        PlanningConstraintContext.capture(message);
        try {
            return action.get();
        } finally {
            AiToolExecutionContext.clear();
            PlanningConstraintContext.clear();
            aiChatRequestContextService.close(requestContext);
        }
    }
}
