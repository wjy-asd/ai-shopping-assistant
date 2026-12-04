package com.example.aixiaogou.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.dto.CartSnapshot;
import com.example.aixiaogou.dto.ConfirmationView;
import com.example.aixiaogou.dto.PaymentResult;
import com.example.aixiaogou.entity.AiConfirmationChallengeEntity;
import com.example.aixiaogou.mapper.AiConfirmationChallengeMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiConfirmationChallengeService {
    public static final String PENDING = "PENDING";
    public static final String CONSUMED = "CONSUMED";
    public static final String REJECTED = "REJECTED";
    public static final String EXPIRED = "EXPIRED";
    public static final String INVALIDATED = "INVALIDATED";

    private record IssuedSecret(String challengeId, String nonce, LocalDateTime expiresAt) {}

    private final AiConfirmationChallengeMapper mapper;
    private final CartSnapshotService snapshotService;
    private final OrderService orderService;
    private final PaymentService paymentService;
    private final ObjectMapper objectMapper;
    private final SecureRandom secureRandom = new SecureRandom();
    private final ConcurrentHashMap<String, IssuedSecret> issuedSecrets = new ConcurrentHashMap<>();
    private final int ttlSeconds;
    private final int maxPendingPerUser;

    public AiConfirmationChallengeService(AiConfirmationChallengeMapper mapper,
                                          CartSnapshotService snapshotService,
                                          OrderService orderService,
                                          PaymentService paymentService,
                                          ObjectMapper objectMapper,
                                          @Value("${ai.confirmation.ttl-seconds:300}") int ttlSeconds,
                                          @Value("${ai.confirmation.max-pending-per-user:5}") int maxPendingPerUser) {
        this.mapper = mapper;
        this.snapshotService = snapshotService;
        this.orderService = orderService;
        this.paymentService = paymentService;
        this.objectMapper = objectMapper;
        this.ttlSeconds = Math.max(30, ttlSeconds);
        this.maxPendingPerUser = Math.max(1, maxPendingPerUser);
    }

    @Transactional
    public void issueCheckout(AiChatRequestContextService.Context context) {
        context = requireContext(context);
        long userId = context.userId();
        CartSnapshot snapshot = snapshotService.captureLocked(userId);
        if (snapshot.items().isEmpty()) throw new DomainException(400, "购物车为空，无法申请结算确认");
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("items", snapshot.items());
        summary.put("totalQuantity", snapshot.totalQuantity());
        summary.put("totalAmount", snapshot.totalAmount());
        issue(context, "CHECKOUT", "CART", "cart", snapshot.totalAmount(), snapshot.schemaVersion(),
                snapshot.fingerprint(), summary);
    }

    @Transactional
    public void issueCancel(AiChatRequestContextService.Context context, String orderNo) {
        context = requireContext(context);
        long userId = context.userId();
        Map<String, Object> order = orderService.getByOrderNo(userId, orderNo);
        BigDecimal amount = CartSnapshotService.money((BigDecimal) order.get("totalAmount"));
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("orderNo", order.get("orderNo"));
        summary.put("status", order.get("status"));
        summary.put("totalAmount", amount);
        summary.put("items", order.get("items"));
        issue(context, "CANCEL_ORDER", "ORDER", orderNo, amount, null, null, summary);
    }

    @Transactional
    public void issuePayment(AiChatRequestContextService.Context context, String paymentNo) {
        context = requireContext(context);
        long userId = context.userId();
        PaymentResult payment = paymentService.get(paymentNo, userId);
        BigDecimal amount = CartSnapshotService.money(payment.amount());
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("paymentNo", payment.paymentNo());
        summary.put("orderNo", payment.orderNo());
        summary.put("status", payment.status());
        summary.put("totalAmount", amount);
        issue(context, "PAYMENT", "PAYMENT", paymentNo, amount, null, null, summary);
    }

    public ConfirmationView takeIssuedView(Long userId, String memoryId, String requestId) {
        IssuedSecret secret = issuedSecrets.remove(requestId);
        if (secret == null) return null;
        AiConfirmationChallengeEntity row = mapper.selectByIssuedRequestId(requestId);
        if (row == null || !row.getChallengeId().equals(secret.challengeId())
                || !row.getUserId().equals(userId) || !row.getMemoryId().equals(memoryId)) {
            return null;
        }
        Map<String, Object> summary = readMap(row.getSnapshotJson());
        return new ConfirmationView(row.getChallengeId(), secret.nonce(), row.getAction(),
                title(row.getAction()), summary, row.getExpiresAt());
    }

    @Transactional
    public void reject(String challengeId, Long userId, String memoryId, String nonce, String requestId) {
        AiConfirmationChallengeEntity row = mapper.selectByChallengeIdForUpdate(challengeId);
        validateOwnerAndNonce(row, userId, memoryId, nonce);
        if (CONSUMED.equals(row.getStatus())) throw new DomainException(409, "确认挑战已经执行");
        if (!PENDING.equals(row.getStatus())) throw new DomainException(409, "确认挑战已失效");
        LocalDateTime now = LocalDateTime.now();
        if (!row.getExpiresAt().isAfter(now)) {
            mapper.transition(row.getId(), PENDING, EXPIRED, requestId, null, null, null, now);
            return;
        }
        if (mapper.transition(row.getId(), PENDING, REJECTED, requestId, null, null, null, now) != 1) {
            throw new DomainException(409, "确认挑战状态已变化");
        }
    }

    public AiConfirmationChallengeEntity lockForExecution(String challengeId) {
        return mapper.selectByChallengeIdForUpdate(challengeId);
    }

    public void validateForExecution(AiConfirmationChallengeEntity row, Long userId, String memoryId,
                                     String nonce, String requestId) {
        validateOwnerAndNonce(row, userId, memoryId, nonce);
        if (row.getIssuedRequestId().equals(requestId)) throw new DomainException(409, "确认必须来自签发后的独立请求");
    }

    public Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("确认挑战数据无法解析", ex);
        }
    }

    public String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("确认挑战数据无法序列化", ex);
        }
    }

    public int transition(AiConfirmationChallengeEntity row, String expected, String target,
                          String requestId, String reference, String resultJson, LocalDateTime consumedAt) {
        return mapper.transition(row.getId(), expected, target, requestId, reference, resultJson,
                consumedAt, LocalDateTime.now());
    }

    @Scheduled(fixedDelayString = "${ai.confirmation.cleanup-ms:60000}")
    public void cleanupExpired() {
        mapper.expireDue();
        LocalDateTime now = LocalDateTime.now();
        issuedSecrets.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
    }

    private void issue(AiChatRequestContextService.Context context,
                       String action, String targetType, String targetId, BigDecimal amount,
                       String snapshotSchema, String snapshotFingerprint, Map<String, Object> summary) {
        context = requireContext(context);
        long userId = context.userId();
        String memoryId = context.memoryId();
        String requestId = context.requestId();
        AiConfirmationChallengeEntity existing = mapper.selectByIssuedRequestId(requestId);
        if (existing != null) return;
        mapper.expireDue();
        if (mapper.countActivePending(userId) >= maxPendingPerUser) {
            throw new DomainException(429, "待确认操作过多，请先处理或等待过期");
        }
        String challengeId = randomToken(24);
        String nonce = randomToken(32);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusSeconds(ttlSeconds);
        AiConfirmationChallengeEntity row = new AiConfirmationChallengeEntity();
        row.setChallengeId(challengeId);
        row.setUserId(userId);
        row.setMemoryId(memoryId);
        row.setAction(action);
        row.setTargetType(targetType);
        row.setTargetId(targetId);
        row.setAmount(amount);
        row.setSnapshotSchema(snapshotSchema);
        row.setSnapshotFingerprint(snapshotFingerprint);
        row.setSnapshotJson(writeJson(summary));
        row.setNonceHash(sha256(nonce));
        row.setStatus(PENDING);
        row.setIssuedRequestId(requestId);
        row.setExpiresAt(expiresAt);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        mapper.insert(row);
        if (issuedSecrets.putIfAbsent(requestId, new IssuedSecret(challengeId, nonce, expiresAt)) != null) {
            throw new DomainException(409, "同一聊天请求只能创建一个确认挑战");
        }
    }

    private AiChatRequestContextService.Context requireContext(
            AiChatRequestContextService.Context context) {
        if (context == null) throw new DomainException(401, "缺少有效的 AI 请求上下文");
        return context;
    }

    private void validateOwnerAndNonce(AiConfirmationChallengeEntity row, Long userId,
                                       String memoryId, String nonce) {
        if (row == null || userId == null || !userId.equals(row.getUserId())) {
            throw new DomainException(404, "确认挑战不存在");
        }
        if (memoryId == null || !memoryId.equals(row.getMemoryId())) {
            throw new DomainException(403, "确认挑战与当前会话不匹配");
        }
        if (nonce == null || !MessageDigest.isEqual(row.getNonceHash().getBytes(StandardCharsets.US_ASCII),
                sha256(nonce).getBytes(StandardCharsets.US_ASCII))) {
            throw new DomainException(403, "确认凭证无效");
        }
    }

    private String title(String action) {
        return switch (action) {
            case "CHECKOUT" -> "确认结算购物车";
            case "CANCEL_ORDER" -> "确认取消订单";
            case "PAYMENT" -> "确认模拟支付";
            default -> "确认操作";
        };
    }

    private String randomToken(int bytes) {
        byte[] value = new byte[bytes];
        secureRandom.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private String sha256(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 不可用", impossible);
        }
    }
}
