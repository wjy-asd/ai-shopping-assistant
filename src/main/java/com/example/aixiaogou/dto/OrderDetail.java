package com.example.aixiaogou.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderDetail(Long id, String orderNo, Long userId, String status,
                          BigDecimal totalAmount, LocalDateTime createdAt,
                          List<OrderItemResult> items) {
}
