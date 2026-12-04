package com.example.aixiaogou.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ProductSearchPreflightTest {
    @Test
    void extractsKeywordAndUpperPriceForNaturalLanguageSearch() {
        var criteria = ProductSearchPreflight.detect("帮我找500元以内适合跑步的鞋").orElseThrow();

        assertEquals("跑步", criteria.keyword());
        assertEquals("500", criteria.maxPrice().toPlainString());
    }

    @Test
    void extractsRangeAndCategoryWithoutHardcodingOnePrompt() {
        var criteria = ProductSearchPreflight.detect("请搜索200到600元的衣服").orElseThrow();

        assertEquals("服装", criteria.category());
        assertEquals("200", criteria.minPrice().toPlainString());
        assertEquals("600", criteria.maxPrice().toPlainString());
    }

    @Test
    void ignoresSideEffectAndUnknownRequests() {
        assertTrue(ProductSearchPreflight.detect("把商品加入购物车").isEmpty());
        assertTrue(ProductSearchPreflight.detect("量子冰箱").isEmpty());
    }

    @Test
    void extractsNaturalBudgetAndOfficeMonitor() {
        var criteria = ProductSearchPreflight.detect("预算1200元，推荐适合办公的显示器").orElseThrow();
        assertEquals("显示器", criteria.keyword());
        assertEquals("1200", criteria.maxPrice().toPlainString());
    }
}
