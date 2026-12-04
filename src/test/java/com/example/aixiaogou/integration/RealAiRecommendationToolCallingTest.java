package com.example.aixiaogou.integration;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.UUID;
import com.example.aixiaogou.ai.SeparateChatAssistant;
import com.example.aixiaogou.service.AiChatRequestContextService;
import com.example.aixiaogou.service.ProductCacheService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(properties = {
        "ai.memory.store=in-memory",
        "ai.rag.vector-store=in-memory",
        "app.cache.product-prefix=aixiaogou:test:quality:20261203:tool-products",
        "mq.enabled=false"
})
@EnabledIfEnvironmentVariable(named = "P001_REAL_CHAT_TOOL_TEST", matches = "true")
class RealAiRecommendationToolCallingTest {
    private static final long PRODUCT_ID = 93001L;
    private static final long USER_ID = 93000L;
    @Autowired JdbcTemplate jdbc;
    @Autowired SeparateChatAssistant assistant;
    @Autowired AiChatRequestContextService contexts;
    @Autowired ProductCacheService cache;

    @BeforeEach
    void seed() {
        assertIsolatedSchema();
        jdbc.update("DELETE FROM product WHERE id=?", PRODUCT_ID);
        jdbc.update("INSERT INTO product(id,name,category,price,stock,description,active) VALUES (?,?,?,?,?,?,1)",
                PRODUCT_ID, "校园降噪耳机", "耳机", new BigDecimal("399.00"), 8,
                "适合学生，主动降噪，轻便，长续航");
        cache.evictAll();
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM product WHERE id=?", PRODUCT_ID);
        cache.evictAll();
    }

    @Test
    void realChatModelCallsRecommendationToolWithoutFabricatingProduct() {
        String memoryId = "quality-chat-" + UUID.randomUUID();
        String first = chat(memoryId, "预算500元，请推荐一款适合学生使用的耳机。只能推荐商品库里真实存在的商品。");
        assertTrue(first.contains("校园降噪耳机"), first);
        assertTrue(first.contains("399"), first);
        assertFalse(first.contains("93002"), first);

        String adjusted = chat(memoryId, "我更想要降噪好、续航长的，预算和类别不变。若没有别的候选就如实说明。");
        assertTrue(adjusted.contains("校园降噪耳机") || adjusted.contains("没有"), adjusted);
    }

    private String chat(String memoryId, String message) {
        AiChatRequestContextService.Context context = contexts.open(USER_ID, memoryId, UUID.randomUUID().toString());
        try {
            return assistant.chat(context.memoryKey(), message);
        } finally {
            contexts.close(context);
        }
    }

    private void assertIsolatedSchema() {
        String schema = jdbc.queryForObject("SELECT DATABASE()", String.class);
        if (schema == null || !schema.startsWith("ai_xiaogou_p0_")) {
            throw new IllegalStateException("Refusing real chat test outside ai_xiaogou_p0_* schema");
        }
    }
}
