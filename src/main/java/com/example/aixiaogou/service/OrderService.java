package com.example.aixiaogou.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.aixiaogou.entity.LogisticsEntity;
import com.example.aixiaogou.entity.OrderEntity;
import com.example.aixiaogou.entity.OrderItemEntity;
import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.mapper.LogisticsMapper;
import com.example.aixiaogou.mapper.OrderItemMapper;
import com.example.aixiaogou.mapper.OrderMapper;
import com.example.aixiaogou.mapper.ProductMapper;
import com.example.aixiaogou.mapper.PaymentMapper;
import com.example.aixiaogou.mapper.CheckoutIdempotencyMapper;
import com.example.aixiaogou.entity.PaymentEntity;
import com.example.aixiaogou.entity.CheckoutIdempotencyEntity;
import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.common.OrderStatus;
import com.example.aixiaogou.common.PaymentStatus;
import com.example.aixiaogou.common.CurrentUserContext;
import com.example.aixiaogou.dto.CartSnapshot;
import com.example.aixiaogou.dto.CartSnapshotItem;
import com.example.aixiaogou.event.ProductCatalogChangedEvent;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;

/**
 * 订单服务：购物车结算生成订单、订单列表、订单详情、取消订单。
 */
@Service
public class OrderService {

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final CartService cartService;
    private final LogisticsMapper logisticsMapper;
    private final ProductMapper productMapper;
    private final PaymentMapper paymentMapper;
    private final CheckoutIdempotencyMapper checkoutIdempotencyMapper;
    private final OrderEventOutboxService orderEventOutboxService;
    private final CartSnapshotService cartSnapshotService;
    private final ApplicationEventPublisher eventPublisher;

    public OrderService(OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                        CartService cartService, LogisticsMapper logisticsMapper,
                        ProductMapper productMapper, PaymentMapper paymentMapper,
                        ApplicationEventPublisher eventPublisher) {
        this(orderMapper, orderItemMapper, cartService, logisticsMapper, productMapper,
                paymentMapper, eventPublisher, null, null, null);
    }

    public OrderService(OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                        CartService cartService, LogisticsMapper logisticsMapper,
                        ProductMapper productMapper, PaymentMapper paymentMapper,
                        ApplicationEventPublisher eventPublisher,
                        CheckoutIdempotencyMapper checkoutIdempotencyMapper) {
        this(orderMapper, orderItemMapper, cartService, logisticsMapper, productMapper, paymentMapper,
                eventPublisher, checkoutIdempotencyMapper, null, null);
    }

    @Autowired
    public OrderService(OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                        CartService cartService, LogisticsMapper logisticsMapper,
                        ProductMapper productMapper, PaymentMapper paymentMapper,
                        ApplicationEventPublisher eventPublisher,
                        CheckoutIdempotencyMapper checkoutIdempotencyMapper,
                         OrderEventOutboxService orderEventOutboxService,
                         CartSnapshotService cartSnapshotService) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.cartService = cartService;
        this.logisticsMapper = logisticsMapper;
        this.productMapper = productMapper;
        this.paymentMapper = paymentMapper;
        this.checkoutIdempotencyMapper = checkoutIdempotencyMapper;
        this.orderEventOutboxService = orderEventOutboxService;
        this.cartSnapshotService = cartSnapshotService;
        this.eventPublisher = eventPublisher;
    }

    public OrderService(OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                        CartService cartService, LogisticsMapper logisticsMapper,
                        ProductMapper productMapper, PaymentMapper paymentMapper,
                        ApplicationEventPublisher eventPublisher,
                        CheckoutIdempotencyMapper checkoutIdempotencyMapper,
                        OrderEventOutboxService orderEventOutboxService) {
        this(orderMapper, orderItemMapper, cartService, logisticsMapper, productMapper, paymentMapper,
                eventPublisher, checkoutIdempotencyMapper, orderEventOutboxService, null);
    }

    /** 购物车结算：生成待支付订单和支付单、明细、物流，扣减库存并清空购物车。 */
    @Transactional
    public Map<String, Object> checkout(Long userId) {
        return checkout(userId, null);
    }

    /** checkout 幂等键只处理重复副作用请求；不传键时保持原有行为。 */
    @Transactional
    public Map<String, Object> checkout(Long userId, String idempotencyKey) {
        if (userId == null || userId <= 0) {
            throw new DomainException(400, "用户 ID 无效");
        }
        String key = normalizeIdempotencyKey(idempotencyKey);
        if (key != null && checkoutIdempotencyMapper != null) {
            CheckoutIdempotencyEntity previous = findIdempotency(userId, key);
            if (previous != null && previous.getOrderNo() != null) return idempotentResult(previous);
        }
        CartSnapshot snapshot = cartSnapshotService != null
                ? cartSnapshotService.captureLocked(userId) : legacySnapshot(userId);
        return checkoutConfirmed(userId, key, snapshot);
    }

    /** 使用已在同一事务内锁定并验证的不可变服务器快照创建订单。 */
    @Transactional
    Map<String, Object> checkoutConfirmed(Long userId, String idempotencyKey, CartSnapshot snapshot) {
        if (snapshot == null || !userId.equals(snapshot.userId()) || snapshot.items().isEmpty()) {
            throw new DomainException(409, "购物车确认快照无效");
        }
        String key = reserveIdempotency(userId, idempotencyKey);
        if (key != null) {
            CheckoutIdempotencyEntity previous = findIdempotency(userId, key);
            if (previous != null && previous.getOrderNo() != null) return idempotentResult(previous);
        }

        for (CartSnapshotItem item : snapshot.items()) {
            ProductEntity product = productMapper.selectById(item.productId());
            if (product == null) throw new DomainException(404, "商品不存在：" + item.productId());
            if (!CartSnapshotService.money(product.getPrice()).equals(item.unitPrice())
                    || !java.util.Objects.equals(product.getName(), item.productName())) {
                throw new DomainException(409, "商品信息已变化，请重新确认购物车");
            }
            if (product.getStock() < item.quantity()) {
                throw new DomainException(400, "商品「" + item.productName() + "」库存不足，无法下单");
            }
        }

        String orderNo = "ORD" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS")) + userId;
        BigDecimal totalAmount = snapshot.totalAmount();

        OrderEntity order = new OrderEntity();
        order.setOrderNo(orderNo);
        order.setUserId(userId);
        order.setTotalAmount(totalAmount);
        order.setStatus(OrderStatus.PENDING_PAYMENT.value());
        order.setCreatedAt(LocalDateTime.now());
        orderMapper.insert(order);

        String paymentNo = null;
        if (paymentMapper != null) {
            PaymentEntity payment = new PaymentEntity();
            paymentNo = "PAY" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS")) + userId;
            payment.setPaymentNo(paymentNo);
            payment.setOrderNo(orderNo); payment.setUserId(userId); payment.setAmount(totalAmount);
            payment.setStatus(com.example.aixiaogou.common.PaymentStatus.PENDING.value()); payment.setCreatedAt(LocalDateTime.now());
            paymentMapper.insert(payment);
        }

        for (CartSnapshotItem item : snapshot.items()) {
            OrderItemEntity detail = new OrderItemEntity();
            detail.setOrderId(order.getId());
            detail.setProductId(item.productId());
            detail.setProductName(item.productName());
            detail.setPrice(item.unitPrice());
            detail.setQuantity(item.quantity());
            detail.setSubtotal(item.subtotal());
            orderItemMapper.insert(detail);
        }

        // 使用数据库条件更新原子扣库存，避免两个并发 checkout 同时通过预检查而超卖。
        for (CartSnapshotItem item : snapshot.items()) {
            if (productMapper.decrementStockIfEnough(item.productId(), item.quantity()) != 1) {
                throw new DomainException(400, "商品【" + item.productName() + "】库存不足，无法下单");
            }
        }
        publishProductCatalogChanged();

        // 生成物流记录（已下单），订单页可跳转物流查询跟踪
        LogisticsEntity logistics = new LogisticsEntity();
        logistics.setOrderNo(orderNo);
        logistics.setUserId(userId);
        logistics.setStatus("已下单");
        logistics.setLocation("订单已生成，待出库");
        logistics.setUpdatedAt(LocalDateTime.now());
        logisticsMapper.insert(logistics);

        // 清空购物车
        cartService.clear(userId);

        if (orderEventOutboxService != null) {
            orderEventOutboxService.appendOrderCreated(orderNo, userId, totalAmount,
                    LocalDateTime.now(), org.slf4j.MDC.get("traceId"));
        }

        Map<String, Object> result = new HashMap<>();
        result.put("orderNo", orderNo);
        result.put("totalAmount", totalAmount);
        result.put("paymentNo", paymentNo);
        if (key != null && checkoutIdempotencyMapper != null) {
            CheckoutIdempotencyEntity record = findIdempotency(userId, key);
            record.setOrderNo(orderNo); record.setTotalAmount(totalAmount); record.setPaymentNo(paymentNo);
            checkoutIdempotencyMapper.updateById(record);
        }
        return result;
    }

    private String reserveIdempotency(Long userId, String idempotencyKey) {
        String key = normalizeIdempotencyKey(idempotencyKey);
        if (key == null || checkoutIdempotencyMapper == null) return key;
        CheckoutIdempotencyEntity reservation = new CheckoutIdempotencyEntity();
        reservation.setUserId(userId); reservation.setIdempotencyKey(key);
        reservation.setCreatedAt(LocalDateTime.now());
        try {
            checkoutIdempotencyMapper.insert(reservation);
        } catch (DuplicateKeyException duplicate) {
            CheckoutIdempotencyEntity previous = findIdempotency(userId, key);
            if (previous != null && previous.getOrderNo() != null) return key;
            throw new DomainException(409, "相同 checkout 请求正在处理中，请勿重复提交");
        }
        return key;
    }

    @SuppressWarnings("unchecked")
    private CartSnapshot legacySnapshot(Long userId) {
        Map<String, Object> cart = cartService.listByUser(userId);
        List<Map<String, Object>> source = (List<Map<String, Object>>) cart.get("items");
        if (source == null || source.isEmpty()) throw new DomainException(400, "购物车为空，无法下单");
        List<CartSnapshotItem> items = source.stream().map(item -> new CartSnapshotItem(
                toLong(item.get("cartId")), toLong(item.get("productId")), (String) item.get("productName"),
                toInteger(item.get("quantity")), CartSnapshotService.money(toBigDecimal(item.get("price"))),
                CartSnapshotService.money(toBigDecimal(item.get("subtotal"))), toInteger(item.get("stock")))).toList();
        BigDecimal total = items.stream().map(CartSnapshotItem::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        int quantity = items.stream().mapToInt(CartSnapshotItem::quantity).sum();
        return new CartSnapshot("legacy-test", userId, items, quantity,
                CartSnapshotService.money(total), "legacy-test");
    }

    private String normalizeIdempotencyKey(String value) {
        if (value == null || value.isBlank()) return null;
        if (value.length() > 100) throw new DomainException(400, "Idempotency-Key 长度不能超过 100");
        return value.trim();
    }

    private Map<String, Object> idempotentResult(CheckoutIdempotencyEntity record) {
        Map<String, Object> result = new HashMap<>();
        result.put("orderNo", record.getOrderNo());
        result.put("totalAmount", record.getTotalAmount());
        result.put("paymentNo", record.getPaymentNo());
        result.put("idempotentReplay", true);
        return result;
    }

    private CheckoutIdempotencyEntity findIdempotency(Long userId, String key) {
        return checkoutIdempotencyMapper.selectOne(new LambdaQueryWrapper<CheckoutIdempotencyEntity>()
                .eq(CheckoutIdempotencyEntity::getUserId, userId)
                .eq(CheckoutIdempotencyEntity::getIdempotencyKey, key));
    }

    /** 我的订单列表（按下单时间倒序，含每单明细） */
    public List<Map<String, Object>> listByUser(Long userId) {
        List<OrderEntity> orders = orderMapper.selectList(
                new LambdaQueryWrapper<OrderEntity>()
                        .eq(OrderEntity::getUserId, userId)
                        .orderByDesc(OrderEntity::getCreatedAt));
        List<Map<String, Object>> result = new ArrayList<>();
        for (OrderEntity order : orders) {
            result.add(toOrderMap(order));
        }
        return result;
    }

    /** 查询指定用户的订单详情，先校验订单归属。 */
    public Map<String, Object> getByOrderNo(Long userId, String orderNo) {
        OrderEntity order = findOwnedOrder(userId, orderNo);
        return toOrderMap(order);
    }

    /** 取消订单：仅待发货订单可取消，状态置为已取消，库存按明细回滚，物流记录同步取消 */
    /** 取消指定用户的订单，订单归属校验位于 Service 层。 */
    @Transactional
    public Map<String, Object> cancel(Long userId, String orderNo) {
        OrderEntity order = findOwnedOrder(userId, orderNo);
        return cancelLoadedOrder(order);
    }

    private OrderEntity findOwnedOrder(Long userId, String orderNo) {
        if (userId == null || userId <= 0) {
            throw new DomainException(400, "用户 ID 无效");
        }
        OrderEntity order = orderMapper.selectOne(
                new LambdaQueryWrapper<OrderEntity>().eq(OrderEntity::getOrderNo, orderNo));
        if (order == null) {
            throw new DomainException(404, "订单不存在：" + orderNo);
        }
        if (!userId.equals(order.getUserId())) {
            throw new DomainException(403, "无权访问其他用户的订单");
        }
        return order;
    }

    private Map<String, Object> cancelLoadedOrder(OrderEntity order) {
        if (OrderStatus.CANCELLED.value().equals(order.getStatus())) {
            return cancelledResult(order.getOrderNo(), true);
        }
        if (OrderStatus.PENDING_SHIPMENT.value().equals(order.getStatus())) {
            throw new DomainException(400, "订单已完成模拟支付，当前没有退款流程，不能取消");
        }
        if (!OrderStatus.PENDING_PAYMENT.value().equals(order.getStatus())) {
            throw new DomainException(400, "订单当前状态为【" + order.getStatus()
                    + "】，只有待支付订单可以取消");
        }

        int transitioned = orderMapper.transitionStatus(order.getId(), order.getUserId(),
                OrderStatus.PENDING_PAYMENT.value(), OrderStatus.CANCELLED.value());
        if (transitioned != 1) {
            OrderEntity latest = orderMapper.selectByIdForUpdate(order.getId());
            if (latest != null && OrderStatus.CANCELLED.value().equals(latest.getStatus())) {
                return cancelledResult(order.getOrderNo(), true);
            }
            if (latest != null && OrderStatus.PENDING_SHIPMENT.value().equals(latest.getStatus())) {
                throw new DomainException(409, "订单已完成模拟支付，取消失败");
            }
            throw new DomainException(409, "订单状态已变化，取消失败");
        }

        if (paymentMapper == null || paymentMapper.cancelUnpaidByOrderNo(order.getOrderNo(), order.getUserId(),
                PaymentStatus.PENDING.value(), PaymentStatus.FAILED.value(), PaymentStatus.CANCELLED.value()) != 1) {
            throw new DomainException(409, "支付单状态已变化，取消失败");
        }

        List<OrderItemEntity> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItemEntity>()
                        .eq(OrderItemEntity::getOrderId, order.getId()));
        for (OrderItemEntity item : items) {
            if (productMapper.incrementStock(item.getProductId(), item.getQuantity()) != 1) {
                throw new IllegalStateException("取消订单恢复库存失败，productId=" + item.getProductId());
            }
        }
        publishProductCatalogChanged();

        LogisticsEntity logistics = logisticsMapper.selectOne(
                new LambdaQueryWrapper<LogisticsEntity>().eq(LogisticsEntity::getOrderNo, order.getOrderNo()));
        if (logistics != null) {
            logistics.setStatus("已取消");
            logistics.setLocation("订单已取消");
            logistics.setUpdatedAt(LocalDateTime.now());
            if (logisticsMapper.updateById(logistics) != 1) {
                throw new IllegalStateException("取消订单更新物流失败，orderNo=" + order.getOrderNo());
            }
        }

        order.setStatus(OrderStatus.CANCELLED.value());
        return cancelledResult(order.getOrderNo(), false);
    }

    private Map<String, Object> cancelledResult(String orderNo, boolean idempotentReplay) {
        return Map.of("orderNo", orderNo, "status", OrderStatus.CANCELLED.value(),
                "idempotentReplay", idempotentReplay);
    }

    private void publishProductCatalogChanged() {
        if (eventPublisher != null) eventPublisher.publishEvent(new ProductCatalogChangedEvent());
    }

    /** 组装订单返回结构（含明细列表） */
    private Map<String, Object> toOrderMap(OrderEntity order) {
        List<OrderItemEntity> details = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItemEntity>()
                        .eq(OrderItemEntity::getOrderId, order.getId()));
        Map<String, Object> map = new HashMap<>();
        map.put("id", order.getId());
        map.put("orderNo", order.getOrderNo());
        map.put("userId", order.getUserId());
        map.put("totalAmount", order.getTotalAmount());
        map.put("status", order.getStatus());
        map.put("createdAt", order.getCreatedAt());
        if (paymentMapper != null) {
            PaymentEntity payment = paymentMapper.selectOne(new LambdaQueryWrapper<PaymentEntity>()
                    .eq(PaymentEntity::getOrderNo, order.getOrderNo()));
            if (payment != null) {
                map.put("paymentNo", payment.getPaymentNo());
                map.put("paymentStatus", payment.getStatus());
            }
        }
        map.put("items", details);
        return map;
    }

    /** 兼容 Number 与 BigDecimal 的金额转换 */
    private BigDecimal toBigDecimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        return BigDecimal.valueOf(((Number) value).doubleValue());
    }

    private Long toLong(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    private Integer toInteger(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }
}
