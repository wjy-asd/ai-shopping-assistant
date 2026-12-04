package com.example.aixiaogou.dto;

import java.math.BigDecimal;

public record PaymentConfirmationRequest(BigDecimal amount, Boolean confirmed) {}
