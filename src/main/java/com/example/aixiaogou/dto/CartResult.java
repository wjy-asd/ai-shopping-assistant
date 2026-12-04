package com.example.aixiaogou.dto;

import java.math.BigDecimal;
import java.util.List;

public record CartResult(List<CartItemResult> items, Integer totalQuantity, BigDecimal totalAmount) {
}
