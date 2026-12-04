package com.example.aixiaogou.integration;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.service.ProductCacheService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

@SpringBootTest(properties = {
        "app.cache.product-prefix=aixiaogou:test:quality:20261203:products",
        "app.cache.product-ttl=30s",
        "ai.memory.store=in-memory",
        "ai.rag.vector-store=in-memory",
        "mq.enabled=false"
})
@EnabledIfEnvironmentVariable(named = "P001_REAL_REDIS_TEST", matches = "true")
class RealRedisProductCacheTest {
    private static final String PREFIX = "aixiaogou:test:quality:20261203:products";
    @Autowired ProductCacheService cache;
    @Autowired StringRedisTemplate redis;

    @AfterEach
    void cleanOnlyIsolatedNamespace() {
        List<String> keys = new ArrayList<>();
        try (Cursor<String> cursor = redis.scan(ScanOptions.scanOptions().match(PREFIX + "*").count(100).build())) {
            cursor.forEachRemaining(keys::add);
        }
        if (!keys.isEmpty()) redis.delete(keys);
    }

    @Test
    void realRedisHitAndGenerationInvalidation() {
        ProductEntity p = new ProductEntity();
        p.setId(90001L); p.setName("Redis隔离测试耳机"); p.setCategory("耳机");
        p.setPrice(new BigDecimal("299.00")); p.setStock(5); p.setActive(true);
        cache.put("available|headset", List.of(p));

        assertEquals("Redis隔离测试耳机", cache.get("available|headset").getFirst().getName());
        cache.evictAll();
        assertNull(cache.get("available|headset"));
    }
}
