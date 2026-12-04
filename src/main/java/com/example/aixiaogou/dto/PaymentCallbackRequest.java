package com.example.aixiaogou.dto;

import java.math.BigDecimal;

/** 模拟支付回调载荷；success 表示模拟支付平台是否成功。 */
public record PaymentCallbackRequest(BigDecimal amount, Boolean success) {}
