package com.example.aixiaogou.ai;

import java.util.List;

/** 脱敏 RAG 评估结果：只包含商品 ID、排名和分数，不返回商品描述或凭据。 */
public record RagEvaluationResult(String query, List<RetrievedProduct> results,
                                  boolean noAnswer, long durationMs) {
    public record RetrievedProduct(Long productId, int rank, double score, String source) { }
}
