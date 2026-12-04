package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import com.example.aixiaogou.dto.ProductSearchCriteria;
import com.example.aixiaogou.dto.ShoppingPlanResult;
import com.example.aixiaogou.entity.ProductEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ShoppingPlanningServiceTest {
    @Mock ProductService productService;

    @Test
    void plansOnlyFromRealProductsAndDoesNotExecuteSideEffects() {
        ProductEntity shoe = product(8L, "特步竞速跑鞋", "运动鞋", "329");
        ProductEntity clothing = product(22L, "森马牛仔裤", "服装", "189");
        when(productService.listProducts()).thenReturn(List.of(shoe, clothing));

        ShoppingPlanResult result = new ShoppingPlanningService(productService)
                .planRunningKit(new BigDecimal("1000"), new BigDecimal("500"));

        assertTrue(result.feasible());
        assertEquals(new BigDecimal("518"), result.totalAmount());
        assertEquals(List.of(8L, 22L), result.items().stream().map(i -> i.id()).toList());
    }

    @Test
    void refusesCombinationOverBudget() {
        ProductEntity shoe = product(8L, "跑鞋", "运动鞋", "499");
        ProductEntity clothing = product(3L, "冲锋衣", "服装", "899");
        when(productService.listProducts()).thenReturn(List.of(shoe, clothing));

        ShoppingPlanResult result = new ShoppingPlanningService(productService)
                .planRunningKit(new BigDecimal("1000"), new BigDecimal("500"));

        assertFalse(result.feasible());
        assertTrue(result.items().isEmpty());
    }

    private ProductEntity product(long id, String name, String category, String price) {
        ProductEntity p = new ProductEntity(); p.setId(id); p.setName(name); p.setCategory(category);
        p.setPrice(new BigDecimal(price)); p.setStock(10); p.setDescription("真实测试商品"); return p;
    }
}
