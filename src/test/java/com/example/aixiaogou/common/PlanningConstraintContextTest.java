package com.example.aixiaogou.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PlanningConstraintContextTest {
    @AfterEach void clear() { PlanningConstraintContext.clear(); }

    @Test
    void extractsExplicitBudgetAndShoeLimitWithoutKeepingRawPrompt() {
        PlanningConstraintContext.capture("预算1000元，需要一套跑步装备，其中跑鞋不能超过500元");
        assertEquals(new BigDecimal("1000"), PlanningConstraintContext.totalBudget());
        assertEquals(new BigDecimal("500"), PlanningConstraintContext.shoeMaxPrice());
    }

    @Test
    void requestBoundaryClearsConstraints() {
        PlanningConstraintContext.capture("总预算1000元，跑鞋最高500元");
        PlanningConstraintContext.clear();
        assertNull(PlanningConstraintContext.totalBudget());
        assertNull(PlanningConstraintContext.shoeMaxPrice());
    }
}
