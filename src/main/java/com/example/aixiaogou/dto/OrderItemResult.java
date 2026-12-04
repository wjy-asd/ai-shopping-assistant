package com.example.aixiaogou.dto;

import java.math.BigDecimal;

public record OrderItemResult(Long productId, String productName, BigDecimal price,
                              Integer quantity, BigDecimal subtotal) {
}
