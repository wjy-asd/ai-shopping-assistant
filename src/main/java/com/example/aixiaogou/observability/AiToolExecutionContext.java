package com.example.aixiaogou.observability;

import java.math.BigDecimal;
import java.util.List;

import com.example.aixiaogou.dto.ProductResult;
import com.example.aixiaogou.entity.ProductEntity;

/**
 * 保存一次同步 AI 请求中最后一次只读商品搜索结果。
 *
 * <p>模型可能已经成功执行 Tool，却没有生成最终文本。这里仅为
 * searchProduct 提供结果兜底，不重试模型，也不会重复执行任何副作用 Tool。</p>
 */
public final class AiToolExecutionContext {
    private static final ThreadLocal<List<ProductResult>> LAST_SEARCH = new ThreadLocal<>();

    private AiToolExecutionContext() {
    }

    public static void record(String toolName, Object result) {
        if (!"searchProduct".equals(toolName) || !(result instanceof List<?> values)) return;
        List<ProductResult> products = values.stream()
                .filter(ProductResult.class::isInstance)
                .map(ProductResult.class::cast)
                .toList();
        if (!products.isEmpty()) LAST_SEARCH.set(products);
    }

    public static void recordSearchCandidates(List<ProductEntity> products) {
        if (products == null || products.isEmpty()) return;
        LAST_SEARCH.set(products.stream()
                .map(product -> new ProductResult(product.getId(), product.getName(), product.getCategory(),
                        product.getPrice(), product.getStock(), product.getDescription()))
                .toList());
    }

    /**
     * 只在模型最终文本为空时调用；有真实搜索结果就直接展示结果，不依赖模型再次生成。
     */
    public static String fallbackResponse(String response) {
        if (response != null && !response.isBlank()) return response;
        List<ProductResult> products = LAST_SEARCH.get();
        if (products != null && !products.isEmpty()) return renderProducts(products);
        return "AI 暂时没有生成文本回复，请稍后重试。";
    }

    public static void clear() {
        LAST_SEARCH.remove();
    }

    static String renderProductsForTest(List<ProductResult> products) {
        return renderProducts(products);
    }

    private static String renderProducts(List<ProductResult> products) {
        StringBuilder text = new StringBuilder("已根据真实商品搜索结果找到以下商品：\n\n")
                .append("| 商品 | 分类 | 价格 | 库存 |\n")
                .append("|---|---|---:|---:|\n");
        for (ProductResult product : products) {
            text.append("| ").append(cell(product.name()))
                    .append(" | ").append(cell(product.category()))
                    .append(" | ¥").append(price(product.price()))
                    .append(" | ").append(product.stock() == null ? "-" : product.stock())
                    .append(" |\n");
        }
        return text.toString();
    }

    private static String cell(String value) {
        return value == null ? "-" : value.replace("|", "\\|").replaceAll("[\\r\\n\\t]", " ");
    }

    private static String price(BigDecimal value) {
        return value == null ? "-" : value.stripTrailingZeros().toPlainString();
    }
}
