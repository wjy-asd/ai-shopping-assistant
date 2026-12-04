package com.example.aixiaogou.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.dto.CartSnapshot;
import com.example.aixiaogou.dto.ConfirmationExecutionResult;
import com.example.aixiaogou.dto.PaymentResult;
import com.example.aixiaogou.entity.AiConfirmationChallengeEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiTransactionConfirmationService {
    private record ActionOutcome(Map<String, Object> data, boolean success, String message) {}
    private final AiConfirmationChallengeService challengeService;
    private final CartSnapshotService snapshotService;
    private final OrderService orderService;
    private final PaymentService paymentService;

    public AiTransactionConfirmationService(AiConfirmationChallengeService challengeService,
                                            CartSnapshotService snapshotService,
                                            OrderService orderService,
                                            PaymentService paymentService) {
        this.challengeService = challengeService;
        this.snapshotService = snapshotService;
        this.orderService = orderService;
        this.paymentService = paymentService;
    }

    @Transactional
    public ConfirmationExecutionResult execute(String challengeId, Long userId, String memoryId,
                                               String nonce, String requestId) {
        AiConfirmationChallengeEntity row = challengeService.lockForExecution(challengeId);
        challengeService.validateForExecution(row, userId, memoryId, nonce, requestId);

        if (AiConfirmationChallengeService.CONSUMED.equals(row.getStatus())) {
            Map<String, Object> stored = challengeService.readMap(row.getResultJson());
            return new ConfirmationExecutionResult(row.getAction(), true,
                    "操作已经成功完成，以下为原执行结果", stored, true);
        }
        if (AiConfirmationChallengeService.PENDING.equals(row.getStatus())
                && !row.getExpiresAt().isAfter(LocalDateTime.now())) {
            Map<String, Object> expired = Map.of("reason", "确认挑战已过期");
            if (challengeService.transition(row, AiConfirmationChallengeService.PENDING,
                    AiConfirmationChallengeService.EXPIRED, requestId, null,
                    challengeService.writeJson(expired), null) != 1) {
                throw new DomainException(409, "确认挑战状态已变化");
            }
            return new ConfirmationExecutionResult(row.getAction(), false,
                    "确认挑战已过期，请重新申请", expired, false);
        }
        if (!AiConfirmationChallengeService.PENDING.equals(row.getStatus())) {
            throw new DomainException(409, "确认挑战已失效，状态：" + row.getStatus());
        }

        ActionOutcome outcome = switch (row.getAction()) {
            case "CHECKOUT" -> executeCheckout(row, userId, requestId);
            case "CANCEL_ORDER" -> new ActionOutcome(executeCancel(row, userId), true, successMessage(row.getAction()));
            case "PAYMENT" -> new ActionOutcome(executePayment(row, userId), true, successMessage(row.getAction()));
            default -> throw new DomainException(400, "不支持的确认操作");
        };
        if (!outcome.success()) {
            return new ConfirmationExecutionResult(row.getAction(), false, outcome.message(), outcome.data(), false);
        }
        Map<String, Object> result = outcome.data();

        String reference = result.get("orderNo") != null ? String.valueOf(result.get("orderNo"))
                : result.get("paymentNo") != null ? String.valueOf(result.get("paymentNo")) : null;
        String json = challengeService.writeJson(result);
        LocalDateTime now = LocalDateTime.now();
        if (challengeService.transition(row, AiConfirmationChallengeService.PENDING,
                AiConfirmationChallengeService.CONSUMED, requestId, reference, json, now) != 1) {
            throw new DomainException(409, "确认挑战状态已变化，交易已回滚");
        }
        return new ConfirmationExecutionResult(row.getAction(), true, successMessage(row.getAction()), result, false);
    }

    private ActionOutcome executeCheckout(AiConfirmationChallengeEntity row, Long userId,
                                          String requestId) {
        CartSnapshot current;
        try {
            current = snapshotService.captureLocked(userId);
        } catch (DomainException changed) {
            return invalidate(row, requestId, "购物车已变化或商品不可用，请重新确认");
        }
        if (!current.fingerprint().equals(row.getSnapshotFingerprint())
                || row.getAmount() == null || current.totalAmount().compareTo(row.getAmount()) != 0) {
            return invalidate(row, requestId, "购物车内容或金额已变化，请重新确认");
        }
        if (current.items().stream().anyMatch(item -> item.observedStock() < item.quantity())) {
            return invalidate(row, requestId, "商品库存不足，请重新确认");
        }
        Map<String, Object> order = orderService.checkoutConfirmed(userId, row.getChallengeId(), current);
        return new ActionOutcome(new LinkedHashMap<>(order), true, successMessage(row.getAction()));
    }

    private ActionOutcome invalidate(AiConfirmationChallengeEntity row, String requestId, String message) {
        Map<String, Object> reason = Map.of("reason", message);
        if (challengeService.transition(row, AiConfirmationChallengeService.PENDING,
                AiConfirmationChallengeService.INVALIDATED, requestId, null,
                challengeService.writeJson(reason), null) != 1) {
            throw new DomainException(409, "确认挑战状态已变化");
        }
        return new ActionOutcome(reason, false, message);
    }

    private Map<String, Object> executeCancel(AiConfirmationChallengeEntity row, Long userId) {
        Map<String, Object> order = orderService.getByOrderNo(userId, row.getTargetId());
        requireSameAmount(row.getAmount(), (BigDecimal) order.get("totalAmount"));
        return new LinkedHashMap<>(orderService.cancel(userId, row.getTargetId()));
    }

    private Map<String, Object> executePayment(AiConfirmationChallengeEntity row, Long userId) {
        PaymentResult current = paymentService.get(row.getTargetId(), userId);
        requireSameAmount(row.getAmount(), current.amount());
        PaymentResult paid = paymentService.confirm(row.getTargetId(), userId, row.getAmount(), true);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("paymentNo", paid.paymentNo());
        result.put("orderNo", paid.orderNo());
        result.put("totalAmount", paid.amount());
        result.put("status", paid.status());
        return result;
    }

    private void requireSameAmount(BigDecimal expected, BigDecimal actual) {
        if (expected == null || actual == null || expected.compareTo(actual) != 0) {
            throw new DomainException(409, "交易金额已经变化，请重新确认");
        }
    }

    private String successMessage(String action) {
        return switch (action) {
            case "CHECKOUT" -> "购物车结算成功";
            case "CANCEL_ORDER" -> "订单取消成功";
            case "PAYMENT" -> "模拟支付成功";
            default -> "操作成功";
        };
    }
}
