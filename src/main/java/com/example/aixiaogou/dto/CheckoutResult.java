package com.example.aixiaogou.dto;

import java.math.BigDecimal;

public record CheckoutResult(String orderNo, BigDecimal totalAmount, String paymentNo) {
}
