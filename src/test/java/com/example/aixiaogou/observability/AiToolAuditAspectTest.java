package com.example.aixiaogou.observability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class AiToolAuditAspectTest {
    @Test
    void redactsConfirmationTokenFromChineseToolResult() {
        String token = "a2514ecb" + "-2a2e-4609-ac35-60ef4cf0f5fc";
        String summary = AiToolAuditAspect.summarizeForTest("确认后请使用令牌：" + token);

        assertFalse(summary.contains(token));
        assertTrue(summary.contains("[REDACTED]"));
    }

    @Test
    void recordsWhitelistedSearchArgumentsWithoutRawPrompt() {
        String summary = AiToolAuditAspect.summarizeArgsForTest("searchProduct",
                "运动鞋\n不要记录整段提示", "鞋类", new BigDecimal("300.00"), new BigDecimal("500.00"));

        assertTrue(summary.contains("keyword=运动鞋 不要记录整段提示"));
        assertTrue(summary.contains("category=鞋类"));
        assertTrue(summary.contains("minPrice=300"));
        assertTrue(summary.contains("maxPrice=500"));
        assertTrue(summary.length() < 300);
    }

    @Test
    void unknownToolArgumentsRemainTypeOnlyAndSensitiveValuesAreNotPersisted() {
        String token = "a2514ecb-2a2e-4609-ac35-60ef4cf0f5fc";
        String summary = AiToolAuditAspect.summarizeArgsForTest("confirmSimulatedPayment", "PAY123", token,
                new BigDecimal("329"));

        assertTrue(summary.contains("String"));
        assertFalse(summary.contains(token));
        assertFalse(summary.contains("PAY123"));
        assertFalse(summary.contains("329"));
    }

    @Test
    void recordsSafeProductIdForCartRemoval() {
        String summary = AiToolAuditAspect.summarizeArgsForTest("removeCartItem", 5L);

        assertTrue(summary.contains("productId=5"));
    }

    @Test
    void recommendationAndHighRiskArgumentsAreAuditedWithoutSensitiveContext() {
        String recommendation = AiToolAuditAspect.summarizeArgsForTest("recommendProducts",
                new BigDecimal("500"), "耳机", "学生", "降噪", 3, "7:memory");
        assertTrue(recommendation.contains("budget=500"));
        assertTrue(recommendation.contains("category=耳机"));
        assertFalse(recommendation.contains("7:memory"));

        String checkout = AiToolAuditAspect.summarizeArgsForTest("requestCheckoutConfirmation", "7:memory");
        assertEquals("requestCheckoutConfirmation{}", checkout);
        String order = AiToolAuditAspect.summarizeArgsForTest("getMyOrderDetail", "ORDER-SECRET", "7:memory");
        assertEquals("getMyOrderDetail{orderNo=[REDACTED]}", order);
    }
}
