package com.example.aixiaogou.dto;

import java.math.BigDecimal;

public record ProductResult(Long id, String name, String category, BigDecimal price,
                            Integer stock, String description) {
}
