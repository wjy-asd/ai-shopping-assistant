package com.example.aixiaogou.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.dto.ProductRecommendationItem;
import com.example.aixiaogou.dto.ProductRecommendationResult;
import com.example.aixiaogou.entity.ProductEntity;
import org.springframework.stereotype.Service;

/** 基于 MySQL 实时商品的确定性候选筛选；模型只能解释这些候选，不能发明商品。 */
@Service
public class ProductRecommendationService {
    private static final int MAX_CONTEXTS = 2_000;
    private final ProductService productService;
    private final Map<String, Constraints> contexts = new ConcurrentHashMap<>();

    public ProductRecommendationService(ProductService productService) {
        this.productService = productService;
    }

    public ProductRecommendationResult recommend(String contextKey, BigDecimal budget, String category,
                                                 String scenario, String preferences, Integer requestedLimit) {
        if (contextKey == null || contextKey.isBlank()) throw new DomainException(401, "推荐会话无效");
        if (budget != null && budget.signum() < 0) throw new DomainException(400, "预算不能为负数");
        int limit = requestedLimit == null ? 3 : Math.max(1, Math.min(requestedLimit, 5));

        Constraints previous = contexts.get(contextKey);
        Constraints current = new Constraints(first(budget, previous == null ? null : previous.budget()),
                text(category, previous == null ? null : previous.category()),
                text(scenario, previous == null ? null : previous.scenario()),
                text(preferences, previous == null ? null : previous.preferences()));
        if (contexts.size() >= MAX_CONTEXTS && !contexts.containsKey(contextKey)) contexts.clear();
        contexts.put(contextKey, current);

        List<Scored> ranked = new ArrayList<>();
        for (ProductEntity product : productService.listAvailableProductsFresh()) {
            if (current.budget() != null && product.getPrice().compareTo(current.budget()) > 0) continue;
            String searchable = normalized(product.getName() + " " + product.getCategory() + " "
                    + (product.getDescription() == null ? "" : product.getDescription()));
            if (current.category() != null && !matchesCategory(searchable, current.category())) continue;
            double score = 1.0;
            score += matchScore(searchable, current.category(), 3.0);
            score += matchScore(searchable, current.scenario(), 2.0);
            score += matchScore(searchable, current.preferences(), 2.5);
            score += scenarioSynonymScore(searchable, current.scenario());
            ranked.add(new Scored(product, score));
        }
        ranked.sort(Comparator.comparingDouble(Scored::score).reversed()
                .thenComparing(item -> item.product().getPrice())
                .thenComparing(item -> item.product().getId()));

        List<ProductRecommendationItem> items = ranked.stream().limit(limit).map(item -> {
            ProductEntity p = item.product();
            return new ProductRecommendationItem(p.getId(), p.getName(), p.getCategory(), p.getPrice(),
                    p.getStock(), reason(current, p));
        }).toList();
        String message = items.isEmpty() ? "当前上架且有库存的商品中没有符合条件的候选，请调整预算或条件。"
                : "以下候选均来自当前 MySQL 商品目录，价格和库存为查询时的真实值。";
        return new ProductRecommendationResult(current.budget(), current.category(), current.scenario(),
                current.preferences(), items, message);
    }

    private boolean matchesCategory(String productText, String category) {
        String c = normalized(category);
        if (productText.contains(c)) return true;
        if (c.contains("耳机")) return productText.contains("耳机") || productText.contains("音频");
        if (c.contains("显示器") || c.contains("屏幕")) return productText.contains("显示器") || productText.contains("屏幕");
        if (c.contains("手机")) return productText.contains("手机") || productText.contains("数码");
        if (c.contains("鞋")) return productText.contains("鞋");
        return false;
    }

    private double matchScore(String searchable, String raw, double weight) {
        if (raw == null) return 0;
        double score = 0;
        for (String part : raw.toLowerCase(Locale.ROOT).split("[\\s,，、;；/]+")) {
            String token = normalized(part);
            if (token.length() >= 2 && searchable.contains(token)) score += weight;
        }
        return score;
    }

    private double scenarioSynonymScore(String text, String scenario) {
        if (scenario == null) return 0;
        String s = normalized(scenario);
        double score = 0;
        if (s.contains("学生") && containsAny(text, "性价比", "轻便", "入门", "学习")) score += 2;
        if (s.contains("办公") && containsAny(text, "办公", "显示器", "降噪", "续航", "人体工学")) score += 2;
        if ((s.contains("游戏") || s.contains("娱乐")) && containsAny(text, "游戏", "电竞", "低延迟", "性能")) score += 2;
        if ((s.contains("旅行") || s.contains("出行")) && containsAny(text, "便携", "轻便", "续航", "旅行")) score += 2;
        if ((s.contains("送礼") || s.contains("女朋友")) && containsAny(text, "礼盒", "精致", "香", "首饰", "耳机")) score += 2;
        if (s.contains("家庭") && containsAny(text, "家用", "家庭", "耐用")) score += 2;
        return score;
    }

    private boolean containsAny(String value, String... needles) {
        for (String needle : needles) if (value.contains(needle)) return true;
        return false;
    }

    private String reason(Constraints constraints, ProductEntity product) {
        List<String> reasons = new ArrayList<>();
        if (constraints.budget() != null) reasons.add("价格不超过预算");
        if (constraints.category() != null) reasons.add("符合类别需求");
        if (constraints.scenario() != null) reasons.add("结合“" + constraints.scenario() + "”场景排序");
        if (constraints.preferences() != null) reasons.add("结合“" + constraints.preferences() + "”偏好排序");
        if (reasons.isEmpty()) reasons.add("当前上架且有库存");
        return String.join("，", reasons) + "；剩余库存 " + product.getStock() + " 件";
    }

    private static BigDecimal first(BigDecimal value, BigDecimal fallback) { return value == null ? fallback : value; }
    private static String text(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
    private static String normalized(String value) { return value.toLowerCase(Locale.ROOT).replaceAll("\\s+", ""); }
    private record Constraints(BigDecimal budget, String category, String scenario, String preferences) { }
    private record Scored(ProductEntity product, double score) { }
}
