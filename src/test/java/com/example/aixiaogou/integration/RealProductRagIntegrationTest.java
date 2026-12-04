package com.example.aixiaogou.integration;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.List;
import com.example.aixiaogou.ai.ProductRetriever;
import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.service.ProductCacheService;
import com.example.aixiaogou.service.ProductRecommendationService;
import com.example.aixiaogou.service.ProductService;
import dev.langchain4j.rag.query.Query;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(properties = {
        "ai.memory.store=in-memory",
        "ai.rag.vector-store=mongodb",
        "ai.rag.embedding.collection=product_embeddings_quality_20261203_rag",
        "app.cache.product-prefix=aixiaogou:test:quality:20261203:rag-products",
        "mq.enabled=false"
})
@EnabledIfEnvironmentVariable(named = "P001_REAL_RAG_TEST", matches = "true")
class RealProductRagIntegrationTest {
    private static final String COLLECTION = "product_embeddings_quality_20261203_rag";
    private static final long HEADSET = 92001L;
    private static final long OFF_SHELF = 92002L;
    private static final long OUT_OF_STOCK = 92003L;

    @Autowired JdbcTemplate jdbc;
    @Autowired ProductRetriever retriever;
    @Autowired ProductService productService;
    @Autowired ProductRecommendationService recommendations;
    @Autowired ProductCacheService cache;
    @Autowired MongoTemplate mongo;

    @BeforeEach
    void seedIsolatedProducts() {
        assertIsolatedSchema();
        deleteProducts();
        insert(HEADSET, "校园降噪耳机", "耳机", "399.00", 8, "适合学生，轻便，主动降噪，续航良好", true);
        insert(OFF_SHELF, "已下架办公显示器", "显示器", "699.00", 5, "办公护眼", false);
        insert(OUT_OF_STOCK, "缺货游戏耳机", "耳机", "299.00", 0, "低延迟游戏", true);
        cache.evictAll();
        mongo.dropCollection(COLLECTION);
        retriever.markDirty();
    }

    @AfterEach
    void cleanup() {
        deleteProducts();
        cache.evictAll();
        mongo.dropCollection(COLLECTION);
        retriever.markDirty();
    }

    @Test
    void realModelMongoAndMysqlReturnOnlyAvailableProductsAndTrackUpdates() {
        var contents = retriever.retrieve(Query.from("预算500元，推荐适合学生且降噪好的耳机"));
        assertFalse(contents.isEmpty());
        String joined = contents.stream().map(c -> c.textSegment().text()).reduce("", String::concat);
        assertTrue(joined.contains("商品ID " + HEADSET));
        assertFalse(joined.contains(Long.toString(OFF_SHELF)));
        assertFalse(joined.contains(Long.toString(OUT_OF_STOCK)));
        assertTrue(retriever.retrieve(Query.from("火星今天的天气如何")).isEmpty());

        var recommendation = recommendations.recommend("92000:rag-real", new BigDecimal("500"),
                "耳机", "学生", "降噪 续航", 3);
        assertEquals(List.of(HEADSET), recommendation.items().stream().map(item -> item.productId()).toList());
        assertEquals(new BigDecimal("399.00"), recommendation.items().getFirst().price());

        ProductEntity changed = productService.getAuthoritativeById(HEADSET);
        changed.setPrice(new BigDecimal("359.00"));
        changed.setDescription("适合学生，轻便，主动降噪，长续航");
        productService.update(changed);
        String updated = retriever.retrieve(Query.from("学生降噪长续航耳机")).getFirst().textSegment().text();
        assertTrue(updated.contains("359.00"));

        changed.setActive(false);
        productService.update(changed);
        String afterOffShelf = retriever.retrieve(Query.from("校园降噪耳机")).stream()
                .map(c -> c.textSegment().text()).reduce("", String::concat);
        assertFalse(afterOffShelf.contains("商品ID " + HEADSET));
    }

    private void insert(long id, String name, String category, String price, int stock,
                        String description, boolean active) {
        jdbc.update("INSERT INTO product(id,name,category,price,stock,description,active) VALUES (?,?,?,?,?,?,?)",
                id, name, category, new BigDecimal(price), stock, description, active);
    }

    private void deleteProducts() {
        jdbc.update("DELETE FROM product WHERE id IN (?,?,?)", HEADSET, OFF_SHELF, OUT_OF_STOCK);
    }

    private void assertIsolatedSchema() {
        String schema = jdbc.queryForObject("SELECT DATABASE()", String.class);
        if (schema == null || !schema.startsWith("ai_xiaogou_p0_")) {
            throw new IllegalStateException("Refusing RAG integration test outside ai_xiaogou_p0_* schema");
        }
    }
}
