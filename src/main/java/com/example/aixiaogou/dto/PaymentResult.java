package com.example.aixiaogou.dto;

import java.math.BigDecimal;

public record PaymentResult(String paymentNo, String orderNo, BigDecimal amount, String status) {}
