package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;
import com.example.aixiaogou.entity.ProductEntity;
import org.junit.jupiter.api.Test;

class ProductRecommendationServiceTest {
    private final ProductService products = mock(ProductService.class);
    private final ProductRecommendationService service = new ProductRecommendationService(products);

    @Test
    void filtersByBudgetCategoryAndRealAvailability() {
        when(products.listAvailableProductsFresh()).thenReturn(List.of(
                product(1, "学生降噪耳机", "耳机", "399.00", 6, "轻便 降噪 性价比"),
                product(2, "旗舰耳机", "耳机", "899.00", 4, "降噪"),
                product(3, "办公显示器", "显示器", "499.00", 3, "办公")));

        var result = service.recommend("7:chat", new BigDecimal("500"), "耳机",
                "学生", "降噪", 3);

        assertEquals(1, result.items().size());
        assertEquals(1L, result.items().getFirst().productId());
        assertEquals(new BigDecimal("399.00"), result.items().getFirst().price());
        assertEquals(6, result.items().getFirst().stock());
    }

    @Test
    void retainsPriorConstraintsPerAuthenticatedConversation() {
        when(products.listAvailableProductsFresh()).thenReturn(List.of(
                product(1, "学生耳机", "耳机", "399", 6, "轻便"),
                product(2, "高端耳机", "耳机", "799", 6, "降噪")));
        service.recommend("7:chat", new BigDecimal("500"), "耳机", "学生", null, 3);

        var adjusted = service.recommend("7:chat", null, null, null, "轻便", 3);

        assertEquals(new BigDecimal("500"), adjusted.budget());
        assertEquals("耳机", adjusted.category());
        assertEquals(1, adjusted.items().size());
    }

    @Test
    void returnsExplicitNoCandidateInsteadOfFabricating() {
        when(products.listAvailableProductsFresh()).thenReturn(List.of());
        var result = service.recommend("7:chat", new BigDecimal("100"), "手机", "办公", null, 3);
        assertTrue(result.items().isEmpty());
        assertTrue(result.message().contains("没有符合条件"));
    }

    @Test
    void multiplePreferenceTokensAffectStableRanking() {
        when(products.listAvailableProductsFresh()).thenReturn(List.of(
                product(1, "基础耳机", "耳机", "299", 6, "轻便"),
                product(2, "通勤耳机", "耳机", "399", 6, "主动降噪 长续航")));
        var result = service.recommend("7:rank", new BigDecimal("500"), "耳机",
                "学生", "降噪 续航", 2);
        assertEquals(2L, result.items().getFirst().productId());
    }

    private ProductEntity product(long id, String name, String category, String price, int stock, String description) {
        ProductEntity p = new ProductEntity();
        p.setId(id); p.setName(name); p.setCategory(category); p.setPrice(new BigDecimal(price));
        p.setStock(stock); p.setDescription(description); p.setActive(true);
        return p;
    }
}
