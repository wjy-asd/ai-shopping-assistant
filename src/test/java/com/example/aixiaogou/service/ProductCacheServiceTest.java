package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.util.List;
import com.example.aixiaogou.entity.ProductEntity;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class ProductCacheServiceTest {
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);

    private ProductCacheService service() {
        when(redis.opsForValue()).thenReturn(values);
        return new ProductCacheService(redis, new ObjectMapper(), Duration.ofMinutes(5));
    }

    @Test
    void namespaceInvalidationNeverUsesBlockingKeys() {
        ProductCacheService service = service();
        service.evictAll();
        verify(values).increment("aixiaogou:products:v2:generation");
        verify(redis, never()).keys(anyString());
    }

    @Test
    void cacheHitDeserializesAndRedisFailureDegradesToMiss() {
        ProductCacheService service = service();
        when(values.get("aixiaogou:products:v2:generation")).thenReturn("4");
        when(values.get(startsWith("aixiaogou:products:v2:4:query:")))
                .thenReturn("[{\"id\":1,\"name\":\"耳机\",\"active\":true}]")
                .thenThrow(new IllegalStateException("redis unavailable"));
        List<ProductEntity> hit = service.get("catalog|all");
        assertEquals("耳机", hit.getFirst().getName());
        assertNull(service.get("catalog|all"));
    }
}
