package com.example.aixiaogou.dto;

import java.math.BigDecimal;
import java.util.List;

/** 只读购物规划结果；规划阶段不修改购物车、订单或支付状态。 */
public record ShoppingPlanResult(BigDecimal totalBudget, BigDecimal shoeMaxPrice,
                                 List<ProductResult> items, BigDecimal totalAmount,
                                 boolean feasible, String message) {
}
