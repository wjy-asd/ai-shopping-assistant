package com.example.aixiaogou.ai;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.example.aixiaogou.dto.ProductSearchCriteria;

/**
 * 识别明显的只读商品查询意图，为模型偶发未发起 Tool 调用时提供真实候选。
 * 不识别任何会产生副作用的购物车、订单或支付指令。
 */
public final class ProductSearchPreflight {
    private static final Pattern RANGE = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(?:到|至|-|~|～)\\s*(\\d+(?:\\.\\d+)?)\\s*元?");
    private static final Pattern MAX = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*元?\\s*(?:以内|以下|不超过)");
    private static final Pattern MIN = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*元?\\s*(?:以上|不少于)");
    private static final Pattern BUDGET = Pattern.compile("(?:预算|价格|价位)[^\\d]{0,4}(\\d+(?:\\.\\d+)?)\\s*元?");

    private ProductSearchPreflight() {
    }

    public static Optional<ProductSearchCriteria> detect(String message) {
        if (message == null || message.isBlank()
                || !message.matches(".*(找|搜索|查询|推荐|看看|需要).*") ) return Optional.empty();

        String keyword = null;
        String category = null;
        if (message.contains("跑步") || message.contains("跑鞋") || message.contains("运动鞋") || message.contains("鞋")) {
            keyword = "跑步";
        } else if (message.contains("手机")) {
            keyword = "手机";
        } else if (message.contains("耳机")) {
            keyword = "耳机";
        } else if (message.contains("显示器") || message.contains("屏幕")) {
            keyword = "显示器";
        } else if (message.contains("服装") || message.contains("衣服")) {
            category = "服装";
        } else if (message.contains("礼物") || message.contains("送礼") || message.contains("女朋友")) {
            keyword = "礼物";
        }
        if (keyword == null && category == null) return Optional.empty();

        BigDecimal min = null;
        BigDecimal max = null;
        Matcher range = RANGE.matcher(message);
        if (range.find()) {
            min = decimal(range.group(1));
            max = decimal(range.group(2));
        } else {
            Matcher maxMatcher = MAX.matcher(message);
            if (maxMatcher.find()) max = decimal(maxMatcher.group(1));
            if (max == null) {
                Matcher budgetMatcher = BUDGET.matcher(message);
                if (budgetMatcher.find()) max = decimal(budgetMatcher.group(1));
            }
            Matcher minMatcher = MIN.matcher(message);
            if (minMatcher.find()) min = decimal(minMatcher.group(1));
        }
        return Optional.of(new ProductSearchCriteria(keyword, category, min, max));
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value);
    }
}
