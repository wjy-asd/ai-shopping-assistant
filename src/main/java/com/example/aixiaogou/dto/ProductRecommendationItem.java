package com.example.aixiaogou.dto;

import java.math.BigDecimal;

public record ProductRecommendationItem(Long productId, String name, String category,
                                        BigDecimal price, Integer stock, String reason) {
}
