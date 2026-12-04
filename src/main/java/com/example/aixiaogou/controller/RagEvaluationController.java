package com.example.aixiaogou.controller;

import com.example.aixiaogou.ai.ProductRetriever;
import com.example.aixiaogou.ai.RagEvaluationResult;
import com.example.aixiaogou.common.CurrentUserContext;
import com.example.aixiaogou.common.Result;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 默认关闭的内部 RAG 评估出口；用于严格 Recall@K，不属于生产业务 API。 */
@RestController
@RequestMapping("/internal/rag-evaluation")
@ConditionalOnProperty(name = "ai.rag.evaluation.enabled", havingValue = "true")
public class RagEvaluationController {
    private final ProductRetriever retriever;

    public RagEvaluationController(ProductRetriever retriever) { this.retriever = retriever; }

    @GetMapping
    public Result<RagEvaluationResult> evaluate(@RequestParam String query) {
        CurrentUserContext.requireUserId();
        return Result.ok(retriever.evaluate(query));
    }
}
