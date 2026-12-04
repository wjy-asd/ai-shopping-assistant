package com.example.aixiaogou.observability;

import java.math.BigDecimal;
import java.util.Arrays;
import com.example.aixiaogou.common.CurrentUserContext;
import com.example.aixiaogou.service.AiToolAuditService;
import dev.langchain4j.agent.tool.Tool;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

/** 通过 Spring AOP 统一记录 LangChain4j Tool 调用，不保存完整 Prompt 或凭据。 */
@Aspect
@Component
public class AiToolAuditAspect {
    private final AiToolAuditService auditService;
    private final ObservabilityMetrics metrics;
    public AiToolAuditAspect(AiToolAuditService auditService, ObservabilityMetrics metrics) {
        this.auditService = auditService; this.metrics = metrics;
    }

    @Around("@annotation(tool)")
    public Object audit(ProceedingJoinPoint point, Tool tool) throws Throwable {
        long start = System.nanoTime();
        boolean success = false;
        Object result = null;
        Throwable failure = null;
        try {
            result = point.proceed();
            success = true;
            AiToolExecutionContext.record(point.getSignature().getName(), result);
            return result;
        } catch (Throwable ex) {
            failure = ex; throw ex;
        } finally {
            long duration = (System.nanoTime() - start) / 1_000_000;
            String name = point.getSignature().getName();
            metrics.toolCalled(name, success);
            try {
                auditService.record(MDC.get("traceId"), safeUserId(), memoryId(point.getArgs()), name,
                        summarizeArgs(point.getSignature().getName(), point.getArgs()),
                        summarize(failure == null ? result : failure.getMessage()),
                        success, duration);
            } catch (RuntimeException ignored) {
                // 审计不可用时不得改变 Tool 的原始业务结果。
            }
        }
    }

    private Long safeUserId() { try { return CurrentUserContext.getUserId(); } catch (RuntimeException ex) { return null; } }
    private String memoryId(Object[] args) {
        String currentMemoryId = CurrentUserContext.getMemoryId();
        if (currentMemoryId != null && !currentMemoryId.isBlank()) return summarize(currentMemoryId);
        for (Object arg : args) if (arg instanceof String value && value.contains(":")) return summarize(value);
        return null;
    }
    private String summarize(Object value) {
        return summarizeForTest(value);
    }

    static String summarizeForTest(Object value) {
        if (value == null) return "";
        String text = String.valueOf(value)
                .replaceAll("(?i)(password|token|confirmationToken|api[_-]?key|secret)\\s*[:=：]\\s*[^,} ]+", "$1=[REDACTED]")
                .replaceAll("(?i)\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b", "[REDACTED]");
        return text.length() > 1000 ? text.substring(0, 1000) : text;
    }

    /**
     * 仅记录经过白名单筛选的业务参数，避免 confirmation token、订单号或 Prompt 原文进入审计。
     * 未列入白名单的 Tool 统一只记录参数类型，默认拒绝未知字段。
     */
    private String summarizeArgs(String toolName, Object[] args) {
        return switch (toolName) {
            case "searchProduct" -> "searchProduct{" +
                    "keyword=" + safeText(arg(args, 0), 80) +
                    ",category=" + safeText(arg(args, 1), 40) +
                    ",minPrice=" + safeDecimal(arg(args, 2)) +
                    ",maxPrice=" + safeDecimal(arg(args, 3)) + "}";
            case "recommendProducts" -> "recommendProducts{" +
                    "budget=" + safeDecimal(arg(args, 0)) +
                    ",category=" + safeText(arg(args, 1), 40) +
                    ",scenario=" + safeText(arg(args, 2), 40) +
                    ",preferences=" + safeText(arg(args, 3), 80) +
                    ",limit=" + safeInteger(arg(args, 4)) + "}";
            case "getProductDetail" -> "getProductDetail{" +
                    "productId=" + safeLong(arg(args, 0)) + "}";
            case "planRunningKit" -> "planRunningKit{" +
                    "totalBudget=" + safeDecimal(arg(args, 0)) +
                    ",shoeMaxPrice=" + safeDecimal(arg(args, 1)) + "}";
            case "addToCart" -> "addToCart{" +
                    "productId=" + safeLong(arg(args, 0)) +
                    ",quantity=" + safeInteger(arg(args, 1)) + "}";
            case "updateCartQuantity" -> "updateCartQuantity{" +
                    "productId=" + safeLong(arg(args, 0)) +
                    ",newQuantity=" + safeInteger(arg(args, 1)) + "}";
            case "removeCartItem" -> "removeCartItem{" +
                    "productId=" + safeLong(arg(args, 0)) + "}";
            case "listMyCart", "listMyOrders", "listMyLogistics", "requestCheckoutConfirmation" ->
                    toolName + "{}";
            case "getMyOrderDetail", "getLogistics", "requestCancelConfirmation" ->
                    toolName + "{orderNo=[REDACTED]}";
            case "getPaymentStatus", "requestPaymentConfirmation" ->
                    toolName + "{paymentNo=[REDACTED]}";
            default -> toolName + " args=" + Arrays.stream(args)
                .map(arg -> arg == null ? "null" : arg.getClass().getSimpleName())
                .toList();
        };
    }

    private Object arg(Object[] args, int index) { return args != null && args.length > index ? args[index] : null; }

    private String safeText(Object value, int maxLength) {
        if (value == null) return "null";
        String text = String.valueOf(value).replaceAll("[\\r\\n\\t]", " ").trim();
        if (text.isEmpty()) return "empty";
        return summarize(text.length() > maxLength ? text.substring(0, maxLength) : text);
    }

    private String safeDecimal(Object value) {
        return value instanceof BigDecimal decimal ? decimal.stripTrailingZeros().toPlainString() : "null";
    }

    private String safeLong(Object value) { return value instanceof Number number ? Long.toString(number.longValue()) : "null"; }

    private String safeInteger(Object value) { return value instanceof Number number ? Integer.toString(number.intValue()) : "null"; }

    static String summarizeArgsForTest(String toolName, Object... args) {
        AiToolAuditAspect probe = new AiToolAuditAspect(null, null);
        return probe.summarizeArgs(toolName, args);
    }
}
