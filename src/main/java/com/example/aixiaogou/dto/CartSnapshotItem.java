package com.example.aixiaogou.dto;

import java.math.BigDecimal;

public record CartSnapshotItem(Long cartId, Long productId, String productName,
                               Integer quantity, BigDecimal unitPrice,
                               BigDecimal subtotal, Integer observedStock) {
}
