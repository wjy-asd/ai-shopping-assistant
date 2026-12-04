package com.example.aixiaogou.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.nio.charset.StandardCharsets;

import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.dto.ProductResult;
import com.example.aixiaogou.dto.ProductSearchCriteria;
import com.example.aixiaogou.dto.ShoppingPlanResult;
import com.example.aixiaogou.entity.ProductEntity;

import org.springframework.stereotype.Service;

/**
 * 有限范围的规划 MVP：提取预算约束后，基于真实商品目录选择跑鞋和服装。
 * 该服务是只读规划，不会隐式加购、结算或支付。
 */
@Service
public class ShoppingPlanningService {
    private static final BigDecimal DEFAULT_BUDGET = new BigDecimal("1000");
    private static final BigDecimal DEFAULT_SHOE_LIMIT = new BigDecimal("500");
    private final ProductService productService;

    public ShoppingPlanningService(ProductService productService) {
        this.productService = productService;
    }

    public ShoppingPlanResult planRunningKit(BigDecimal totalBudget, BigDecimal shoeMaxPrice) {
        BigDecimal budget = totalBudget == null ? DEFAULT_BUDGET : totalBudget;
        BigDecimal shoeLimit = shoeMaxPrice == null ? DEFAULT_SHOE_LIMIT : shoeMaxPrice;
        if (budget.signum() < 0 || shoeLimit.signum() < 0) {
            throw new DomainException(400, "预算不能为负数");
        }
        List<ProductEntity> catalog = productService.listProducts();
        List<ProductEntity> shoes = available(catalog.stream()
                .filter(p -> normalize(p.getCategory()).contains("运动鞋")
                        && normalize(p.getName()).contains("跑鞋")
                        && p.getPrice().compareTo(shoeLimit) <= 0).toList());
        if (shoes.isEmpty()) {
            shoes = available(catalog.stream()
                    .filter(p -> normalize(p.getCategory()).contains("运动鞋")
                            && p.getPrice().compareTo(shoeLimit) <= 0).toList());
        }
        List<ProductEntity> clothes = available(catalog.stream()
                .filter(p -> normalize(p.getCategory()).contains("服装")).toList());
        if (shoes.isEmpty() || clothes.isEmpty()) {
            return new ShoppingPlanResult(budget, shoeLimit, List.of(), BigDecimal.ZERO, false,
                    "真实商品目录中没有满足跑鞋或服装约束的可售商品");
        }
        ProductEntity shoe = shoes.get(0);
        ProductEntity clothing = clothes.get(0);
        BigDecimal total = shoe.getPrice().add(clothing.getPrice());
        if (total.compareTo(budget) > 0) {
            return new ShoppingPlanResult(budget, shoeLimit, List.of(), total, false,
                    "真实商品组合超过总预算，未执行任何购物车操作");
        }
        return new ShoppingPlanResult(budget, shoeLimit,
                List.of(toResult(shoe), toResult(clothing)), total, true,
                "已根据真实商品数据生成候选组合；加入购物车前仍需用户明确指示");
    }

    private List<ProductEntity> available(List<ProductEntity> products) {
        List<ProductEntity> result = new ArrayList<>(products == null ? List.of() : products);
        result.removeIf(p -> p == null || p.getStock() == null || p.getStock() <= 0);
        result.sort(Comparator.comparing(ProductEntity::getPrice));
        return result;
    }

    private ProductResult toResult(ProductEntity p) {
        return new ProductResult(p.getId(), normalize(p.getName()), normalize(p.getCategory()), p.getPrice(), p.getStock(), normalize(p.getDescription()));
    }

    /** 兼容历史初始化脚本导致的 UTF-8 -> Latin-1 双重编码；正确文本保持不变。 */
    private String normalize(String value) {
        if (value == null || value.isBlank() || !(value.contains("Ã") || value.contains("è")
                || value.contains("æ") || value.contains("å") || value.contains("ä"))) return value;
        try {
            return new String(value.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return value;
        }
    }
}
