package com.example.aixiaogou.dto;

import java.math.BigDecimal;
import java.util.List;

public record ProductRecommendationResult(BigDecimal budget, String category, String scenario,
                                          String preferences, List<ProductRecommendationItem> items,
                                          String message) {
}
