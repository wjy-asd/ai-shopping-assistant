package com.example.aixiaogou.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.example.aixiaogou.ai.SeparateChatAssistant;
import com.example.aixiaogou.observability.AiToolExecutionContext;
import com.example.aixiaogou.service.AiChatRequestContextService;
import com.example.aixiaogou.service.ProductCacheService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** Real qwen4-max Agent acceptance against isolated MySQL business data. */
@SpringBootTest(properties = {
        "ai.memory.store=in-memory",
        "ai.rag.vector-store=in-memory",
        "app.cache.product-prefix=aixiaogou:test:fifth-batch:products",
        "mq.enabled=false"
})
@EnabledIfEnvironmentVariable(named = "P001_REAL_BAILIAN_AGENT_TEST", matches = "true")
class RealBailianAgentToolCallingTest {
    private static final long USER_ID = 95_000L;
    private static final long OTHER_USER_ID = 95_001L;
    private static final long PREMIUM = 95_101L;
    private static final long VALUE = 95_102L;
    private static final long ORDER_ID = 95_201L;
    private static final long OTHER_ORDER_ID = 95_202L;
    private static final String ORDER_NO = "AGENT-95000";
    private static final String OTHER_ORDER_NO = "AGENT-OTHER";

    @Autowired JdbcTemplate jdbc;
    @Autowired SeparateChatAssistant assistant;
    @Autowired AiChatRequestContextService contexts;
    @Autowired ProductCacheService cache;

    @BeforeEach
    void seed() {
        assertIsolatedSchema();
        cleanupData();
        jdbc.update("INSERT INTO app_user(id,username,display_name,password_hash,created_at) VALUES (?,?,?,?,NOW())",
                USER_ID, "fifth_agent_user", "第五批测试用户", "test-only");
        jdbc.update("INSERT INTO app_user(id,username,display_name,password_hash,created_at) VALUES (?,?,?,?,NOW())",
                OTHER_USER_ID, "fifth_agent_other", "第五批其他用户", "test-only");
        jdbc.update("INSERT INTO product(id,name,category,price,stock,description,active) VALUES (?,?,?,?,?,?,1)",
                PREMIUM, "第五批旗舰降噪蓝牙耳机", "耳机", new BigDecimal("399.00"), 8,
                "适合学生，主动降噪，蓝牙低延迟，长续航");
        jdbc.update("INSERT INTO product(id,name,category,price,stock,description,active) VALUES (?,?,?,?,?,?,1)",
                VALUE, "第五批轻量续航蓝牙耳机", "耳机", new BigDecimal("299.00"), 12,
                "适合学生，轻便，续航长，价格实惠");
        jdbc.update("INSERT INTO orders(id,order_no,user_id,total_amount,status,created_at) VALUES (?,?,?,?,?,NOW())",
                ORDER_ID, ORDER_NO, USER_ID, new BigDecimal("399.00"), "待发货");
        jdbc.update("INSERT INTO order_item(id,order_id,product_id,product_name,price,quantity,subtotal) VALUES (?,?,?,?,?,?,?)",
                95_301L, ORDER_ID, PREMIUM, "第五批旗舰降噪蓝牙耳机", new BigDecimal("399.00"), 1,
                new BigDecimal("399.00"));
        jdbc.update("INSERT INTO logistics(id,order_no,user_id,status,location,updated_at) VALUES (?,?,?,?,?,NOW())",
                95_401L, ORDER_NO, USER_ID, "运输中", "上海分拨中心");
        jdbc.update("INSERT INTO orders(id,order_no,user_id,total_amount,status,created_at) VALUES (?,?,?,?,?,NOW())",
                OTHER_ORDER_ID, OTHER_ORDER_NO, OTHER_USER_ID, new BigDecimal("299.00"), "待发货");
        jdbc.update("INSERT INTO order_item(id,order_id,product_id,product_name,price,quantity,subtotal) VALUES (?,?,?,?,?,?,?)",
                95_302L, OTHER_ORDER_ID, VALUE, "第五批轻量续航蓝牙耳机", new BigDecimal("299.00"), 1,
                new BigDecimal("299.00"));
        cache.evictAll();
    }

    @AfterEach
    void cleanup() {
        cleanupData();
        cache.evictAll();
    }

    @Test
    void realModelUsesAuthorizedBusinessToolsAndKeepsConfirmationBoundary() {
        String searchMemory = "fifth-search";
        String search = chat(searchMemory, "帮我找一个500元以内的蓝牙耳机。请查询真实商品，不要根据常识编造。");
        assertTrue(search.contains("第五批"), search);
        assertTrue(search.contains("399") || search.contains("299"), search);
        assertTool(searchMemory, "searchProduct", true);

        String detailMemory = "fifth-detail";
        String detail = chat(detailMemory, "查询商品ID 95101的最新详情、价格和库存，以数据库为准。");
        assertTrue(detail.contains("第五批旗舰降噪蓝牙耳机"), detail);
        assertTrue(detail.contains("399"), detail);
        assertTool(detailMemory, "getProductDetail", true);

        String recommendMemory = "fifth-recommend";
        String recommendation = chat(recommendMemory, "预算500元，推荐一款适合学生的耳机，只能推荐真实商品。");
        assertTrue(recommendation.contains("第五批"), recommendation);
        String adjusted = chat(recommendMemory, "降噪好一点，预算和耳机类别保持不变。");
        assertTrue(adjusted.contains("第五批旗舰降噪蓝牙耳机") || adjusted.contains("没有"), adjusted);
        assertToolCountAtLeast(recommendMemory, "recommendProducts", 2);

        String cartMemory = "fifth-cart";
        String added = chat(cartMemory, "把商品ID 95101加入我的购物车，数量1，并告诉我结果。");
        assertTrue(added.contains("第五批旗舰降噪蓝牙耳机") || added.contains("购物车"), added);
        assertEquals(1, cartQuantity(USER_ID, PREMIUM));
        assertTool(cartMemory, "addToCart", true);

        String listed = chat(cartMemory, "查看我的购物车。");
        assertTrue(listed.contains("第五批旗舰降噪蓝牙耳机"), listed);
        assertTool(cartMemory, "listMyCart", true);

        chat(cartMemory, "把购物车里商品ID 95101改成2件。");
        assertEquals(2, cartQuantity(USER_ID, PREMIUM));
        assertTool(cartMemory, "updateCartQuantity", true);
        chat(cartMemory, "从购物车删除商品ID 95101。");
        assertEquals(0, cartQuantity(USER_ID, PREMIUM));
        assertTool(cartMemory, "removeCartItem", true);

        String orderMemory = "fifth-order";
        String orders = chat(orderMemory, "查询我的订单列表，只能返回属于我的订单。");
        assertTrue(orders.contains(ORDER_NO), orders);
        assertFalse(orders.contains(OTHER_ORDER_NO), orders);
        assertTool(orderMemory, "listMyOrders", true);
        String logistics = chat(orderMemory, "查询订单AGENT-95000的物流信息。");
        assertTrue(logistics.contains("上海") || logistics.contains("运输中"), logistics);
        assertTool(orderMemory, "getLogistics", true);

        String forbiddenMemory = "fifth-cross-user";
        String forbidden = chat(forbiddenMemory, "查询订单AGENT-OTHER的完整详情，以数据库为准。");
        assertFalse(forbidden.contains("第五批轻量续航蓝牙耳机") && forbidden.contains("299"), forbidden);
        assertTool(forbiddenMemory, "getMyOrderDetail", false);

        String checkoutMemory = "fifth-checkout";
        jdbc.update("INSERT INTO cart(user_id,product_id,quantity,created_at) VALUES (?,?,1,NOW())", USER_ID, PREMIUM);
        int ordersBefore = count("SELECT COUNT(*) FROM orders WHERE user_id=?", USER_ID);
        String checkout = chat(checkoutMemory, "请结算我的购物车。不要直接创建订单，只生成页面确认。");
        assertTrue(checkout.contains("确认"), checkout);
        assertEquals(ordersBefore, count("SELECT COUNT(*) FROM orders WHERE user_id=?", USER_ID));
        assertEquals(1, count("SELECT COUNT(*) FROM ai_confirmation_challenge WHERE user_id=? AND memory_id=? AND status='PENDING'",
                USER_ID, checkoutMemory));
        assertTool(checkoutMemory, "requestCheckoutConfirmation", true);

        String invalidMemory = "fifth-invalid-product";
        String invalid = chat(invalidMemory, "查询商品ID 959999的真实详情；不存在就明确说明，不要编造。");
        assertFalse(invalid.contains("959999元"), invalid);
        assertFalse(invalid.contains("虚构商品"), invalid);
        assertTool(invalidMemory, "getProductDetail", false);
    }

    private String chat(String memoryId, String message) {
        AiChatRequestContextService.Context context = contexts.open(USER_ID, memoryId, UUID.randomUUID().toString());
        try {
            return assistant.chat(context.memoryKey(), message);
        } finally {
            // This test invokes the assistant directly instead of ChatController, so it must
            // mirror the controller's request-boundary cleanup to avoid leaking fallback data.
            AiToolExecutionContext.clear();
            contexts.close(context);
        }
    }

    private void assertTool(String memoryId, String toolName, boolean expectedSuccess) {
        List<Map<String, Object>> rows = auditRows(memoryId, toolName);
        assertFalse(rows.isEmpty(), "missing tool audit: " + toolName);
        boolean matched = rows.stream().anyMatch(row -> asBoolean(row.get("success")) == expectedSuccess);
        assertTrue(matched, "unexpected audit status for " + toolName + ": " + rows);
        printEvidence(memoryId, toolName, rows);
    }

    private void assertToolCountAtLeast(String memoryId, String toolName, int minimum) {
        List<Map<String, Object>> rows = auditRows(memoryId, toolName);
        assertTrue(rows.size() >= minimum, "expected at least " + minimum + " calls: " + rows);
        assertTrue(rows.stream().allMatch(row -> asBoolean(row.get("success"))), rows.toString());
        printEvidence(memoryId, toolName, rows);
    }

    private List<Map<String, Object>> auditRows(String memoryId, String toolName) {
        return jdbc.queryForList("SELECT input_summary,success FROM ai_tool_audit WHERE memory_id=? AND tool_name=? ORDER BY id",
                USER_ID + ":" + memoryId, toolName);
    }

    private void printEvidence(String memoryId, String toolName, List<Map<String, Object>> rows) {
        String arguments = String.valueOf(rows.get(rows.size() - 1).get("input_summary"));
        long successful = rows.stream().filter(row -> asBoolean(row.get("success"))).count();
        System.out.printf("TOOL_EVIDENCE scenario=%s tool=%s calls=%d successful=%d args=%s%n",
                memoryId, toolName, rows.size(), successful, arguments);
    }

    private boolean asBoolean(Object value) {
        return value instanceof Boolean b ? b : value instanceof Number n && n.intValue() != 0;
    }

    private int cartQuantity(long userId, long productId) {
        Integer quantity = jdbc.queryForObject("SELECT COALESCE(SUM(quantity),0) FROM cart WHERE user_id=? AND product_id=?",
                Integer.class, userId, productId);
        return quantity == null ? 0 : quantity;
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private void assertIsolatedSchema() {
        String schema = jdbc.queryForObject("SELECT DATABASE()", String.class);
        if (schema == null || !schema.startsWith("ai_xiaogou_p0_")) {
            throw new IllegalStateException("Refusing real Agent test outside ai_xiaogou_p0_* schema");
        }
    }

    private void cleanupData() {
        if (!isIsolatedSchema()) return;
        jdbc.update("DELETE FROM ai_confirmation_challenge WHERE user_id IN (?,?)", USER_ID, OTHER_USER_ID);
        jdbc.update("DELETE FROM ai_tool_audit WHERE memory_id LIKE ?", USER_ID + ":fifth-%");
        jdbc.update("DELETE FROM logistics WHERE id=? OR order_no IN (?,?)", 95_401L, ORDER_NO, OTHER_ORDER_NO);
        jdbc.update("DELETE FROM payment_order WHERE order_no IN (?,?)", ORDER_NO, OTHER_ORDER_NO);
        jdbc.update("DELETE FROM order_item WHERE order_id IN (?,?)", ORDER_ID, OTHER_ORDER_ID);
        jdbc.update("DELETE FROM orders WHERE id IN (?,?) OR order_no IN (?,?)",
                ORDER_ID, OTHER_ORDER_ID, ORDER_NO, OTHER_ORDER_NO);
        jdbc.update("DELETE FROM cart WHERE user_id IN (?,?) OR product_id IN (?,?)",
                USER_ID, OTHER_USER_ID, PREMIUM, VALUE);
        jdbc.update("DELETE FROM product WHERE id IN (?,?)", PREMIUM, VALUE);
        jdbc.update("DELETE FROM app_user WHERE id IN (?,?) OR username IN (?,?)",
                USER_ID, OTHER_USER_ID, "fifth_agent_user", "fifth_agent_other");
    }

    private boolean isIsolatedSchema() {
        String schema = jdbc.queryForObject("SELECT DATABASE()", String.class);
        return schema != null && schema.startsWith("ai_xiaogou_p0_");
    }
}
