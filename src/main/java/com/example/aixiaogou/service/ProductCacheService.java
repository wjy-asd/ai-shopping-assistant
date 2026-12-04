package com.example.aixiaogou.service;

import java.time.Duration;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import com.example.aixiaogou.entity.ProductEntity;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import com.example.aixiaogou.observability.ObservabilityMetrics;
import com.example.aixiaogou.event.ProductCatalogChangedEvent;

/** Redis 商品查询缓存；连接失败只影响缓存，不影响 MySQL 主流程。 */
@Service
public class ProductCacheService {
    private static final String DEFAULT_PREFIX = "aixiaogou:products:v2";
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final Duration ttl;
    private final ObservabilityMetrics metrics;
    private final String prefix;
    private final String generationKey;

    public ProductCacheService(StringRedisTemplate redis, ObjectMapper objectMapper,
                               Duration ttl) { this(redis, objectMapper, ttl, null, DEFAULT_PREFIX); }
    @Autowired
    public ProductCacheService(StringRedisTemplate redis, ObjectMapper objectMapper,
                               @Value("${app.cache.product-ttl:300s}") Duration ttl,
                               ObservabilityMetrics metrics,
                               @Value("${app.cache.product-prefix:aixiaogou:products:v2}") String prefix) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.ttl = ttl;
        this.metrics = metrics;
        this.prefix = normalizePrefix(prefix);
        this.generationKey = this.prefix + ":generation";
    }

    public List<ProductEntity> get(String key) {
        try {
            String json = redis.opsForValue().get(cacheKey("query", key));
            if (json == null) { if (metrics != null) metrics.redisMiss(); return null; }
            if (metrics != null) metrics.redisHit();
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ignored) {
            if (metrics != null) metrics.redisFallback();
            return null;
        }
    }

    public void put(String key, List<ProductEntity> products) {
        try {
            redis.opsForValue().set(cacheKey("query", key), objectMapper.writeValueAsString(products), ttl);
        } catch (JsonProcessingException | RuntimeException ignored) {
            if (metrics != null) metrics.redisFallback();
            // Redis 是加速层，序列化或连接失败时由 MySQL 继续提供真实数据。
        }
    }

    public void evictAll() {
        try {
            // 版本命名空间失效：O(1)，不在生产 Redis 上执行阻塞式 KEYS。
            redis.opsForValue().increment(generationKey);
        } catch (RuntimeException ignored) {
            if (metrics != null) metrics.redisFallback();
            // 缓存清理失败不阻断 MySQL 主流程；短 TTL 最终收敛。
        }
    }

    public ProductEntity getById(Long id) {
        if (id == null) return null;
        try {
            String json = redis.opsForValue().get(cacheKey("detail", id.toString()));
            if (json == null) { if (metrics != null) metrics.redisMiss(); return null; }
            if (metrics != null) metrics.redisHit();
            return objectMapper.readValue(json, ProductEntity.class);
        } catch (Exception ignored) {
            if (metrics != null) metrics.redisFallback();
            return null;
        }
    }

    public void putById(ProductEntity product) {
        if (product == null || product.getId() == null) return;
        try {
            redis.opsForValue().set(cacheKey("detail", product.getId().toString()),
                    objectMapper.writeValueAsString(product), ttl);
        } catch (JsonProcessingException | RuntimeException ignored) {
            if (metrics != null) metrics.redisFallback();
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onProductCatalogChanged(ProductCatalogChangedEvent ignored) {
        evictAll();
    }

    private String cacheKey(String kind, String rawKey) {
        return prefix + ":" + generation() + ":" + kind + ":" + sha256(rawKey == null ? "" : rawKey);
    }

    private String generation() {
        String value = redis.opsForValue().get(generationKey);
        if (value != null) return value;
        Boolean initialized = redis.opsForValue().setIfAbsent(generationKey, "1");
        if (Boolean.TRUE.equals(initialized)) return "1";
        String concurrentValue = redis.opsForValue().get(generationKey);
        return concurrentValue == null ? "1" : concurrentValue;
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("JVM 缺少 SHA-256", impossible);
        }
    }

    private String normalizePrefix(String value) {
        String normalized = value == null || value.isBlank() ? DEFAULT_PREFIX : value.trim();
        while (normalized.endsWith(":")) normalized = normalized.substring(0, normalized.length() - 1);
        return normalized;
    }
}
