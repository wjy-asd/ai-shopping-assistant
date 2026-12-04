package com.example.aixiaogou.observability;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.example.aixiaogou.dto.ProductResult;

class AiToolExecutionContextTest {
    @AfterEach
    void clearContext() {
        AiToolExecutionContext.clear();
    }

    @Test
    void rendersSuccessfulSearchWhenModelReturnsBlankText() {
        AiToolExecutionContext.record("searchProduct", List.of(
                new ProductResult(1L, "跑鞋|轻量", "运动鞋", new BigDecimal("399"), 10, "")));

        String response = AiToolExecutionContext.fallbackResponse(" ");

        assertTrue(response.contains("跑鞋\\|轻量"));
        assertTrue(response.contains("¥399"));
        assertFalse(response.isBlank());
    }

    @Test
    void doesNotReusePreviousSearchAcrossRequests() {
        assertTrue(AiToolExecutionContext.fallbackResponse(null).contains("暂时没有生成"));
    }

    @Test
    void keepsNonBlankModelResponseUnchanged() {
        AiToolExecutionContext.record("searchProduct", List.of(
                new ProductResult(1L, "商品", "分类", new BigDecimal("1"), 1, "")));

        assertTrue(AiToolExecutionContext.fallbackResponse("模型已正常回答").equals("模型已正常回答"));
    }
}
