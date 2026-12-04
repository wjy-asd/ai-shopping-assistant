package com.example.aixiaogou.dto;

import java.math.BigDecimal;

public record CartItemResult(Long cartId, Long productId, String productName, String category,
                             BigDecimal price, Integer quantity, Integer stock,
                             BigDecimal subtotal) {
}
