package com.example.aixiaogou.dto;

import java.math.BigDecimal;

/** 商品搜索条件；所有字段均可选。 */
public record ProductSearchCriteria(String keyword, String category,
                                    BigDecimal minPrice, BigDecimal maxPrice) {
}
