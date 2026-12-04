package com.example.aixiaogou.common;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 请求级规划约束。它只保存结构化数字，不保存原始用户消息，避免模型漏传参数时放宽用户约束。
 */
public final class PlanningConstraintContext {
    private static final ThreadLocal<BigDecimal> TOTAL_BUDGET = new ThreadLocal<>();
    private static final ThreadLocal<BigDecimal> SHOE_MAX_PRICE = new ThreadLocal<>();
    private static final Pattern TOTAL = Pattern.compile("(?:总)?预算\\s*(?:为|是|不超过|以内)?\\s*(\\d+(?:\\.\\d+)?)");
    private static final Pattern SHOE_LIMIT = Pattern.compile("跑鞋.{0,16}?(?:不能超过|不超过|最高|上限|预算(?:不超过|最高)?)\\s*(\\d+(?:\\.\\d+)?)");

    private PlanningConstraintContext() {}

    public static void capture(String message) {
        clear();
        if (message == null || message.isBlank()) return;
        TOTAL_BUDGET.set(decimal(TOTAL.matcher(message)));
        SHOE_MAX_PRICE.set(decimal(SHOE_LIMIT.matcher(message)));
    }

    public static BigDecimal totalBudget() { return TOTAL_BUDGET.get(); }
    public static BigDecimal shoeMaxPrice() { return SHOE_MAX_PRICE.get(); }

    public static void clear() {
        TOTAL_BUDGET.remove();
        SHOE_MAX_PRICE.remove();
    }

    private static BigDecimal decimal(Matcher matcher) {
        return matcher.find() ? new BigDecimal(matcher.group(1)) : null;
    }
}
