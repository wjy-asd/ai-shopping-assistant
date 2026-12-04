package com.example.aixiaogou.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.common.OrderStatus;
import com.example.aixiaogou.common.PaymentStatus;
import com.example.aixiaogou.dto.PaymentResult;
import com.example.aixiaogou.entity.OrderEntity;
import com.example.aixiaogou.entity.PaymentEntity;
import com.example.aixiaogou.mapper.OrderMapper;
import com.example.aixiaogou.mapper.PaymentMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 模拟支付状态机，不连接任何真实支付平台。 */
@Service
public class PaymentService {
    private final PaymentMapper paymentMapper;
    private final OrderMapper orderMapper;

    public PaymentService(PaymentMapper paymentMapper, OrderMapper orderMapper) {
        this.paymentMapper = paymentMapper;
        this.orderMapper = orderMapper;
    }

    @Transactional
    public PaymentResult create(String orderNo, Long userId, BigDecimal amount) {
        OrderEntity order = ownedOrder(orderNo, userId);
        requireAmount(order.getTotalAmount(), amount);
        if (!OrderStatus.PENDING_PAYMENT.value().equals(order.getStatus())) throw new DomainException(400, "当前订单不可创建支付单");
        PaymentEntity old = paymentMapper.selectOne(new LambdaQueryWrapper<PaymentEntity>()
                .eq(PaymentEntity::getOrderNo, orderNo));
        if (old != null) return result(old);
        PaymentEntity payment = new PaymentEntity();
        payment.setPaymentNo("PAY" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS")) + userId);
        payment.setOrderNo(orderNo); payment.setUserId(userId); payment.setAmount(amount);
        payment.setStatus(PaymentStatus.PENDING.value()); payment.setCreatedAt(LocalDateTime.now());
        paymentMapper.insert(payment);
        return result(payment);
    }

    @Transactional
    public PaymentResult confirm(String paymentNo, Long userId, BigDecimal amount, boolean confirmed) {
        if (!confirmed) throw new DomainException(400, "支付前需要用户明确确认");
        PaymentEntity payment = ownedPayment(paymentNo, userId);
        requireAmount(payment.getAmount(), amount);
        if (PaymentStatus.SUCCESS.value().equals(payment.getStatus())) return result(payment);
        if (PaymentStatus.CANCELLED.value().equals(payment.getStatus())) {
            throw new DomainException(409, "订单已取消，不能支付");
        }
        if (!PaymentStatus.PENDING.value().equals(payment.getStatus())) throw new DomainException(400, "支付单状态不可支付");
        OrderEntity order = ownedOrder(payment.getOrderNo(), userId);
        if (OrderStatus.CANCELLED.value().equals(order.getStatus())) throw new DomainException(409, "订单已取消，不能支付");
        if (!OrderStatus.PENDING_PAYMENT.value().equals(order.getStatus())) throw new DomainException(400, "订单状态不可支付");

        int orderTransitioned = orderMapper.transitionStatus(order.getId(), userId,
                OrderStatus.PENDING_PAYMENT.value(), OrderStatus.PENDING_SHIPMENT.value());
        if (orderTransitioned != 1) {
            OrderEntity latestOrder = orderMapper.selectByIdForUpdate(order.getId());
            if (latestOrder != null && OrderStatus.CANCELLED.value().equals(latestOrder.getStatus())) {
                throw new DomainException(409, "订单已取消，支付失败");
            }
            if (latestOrder != null && OrderStatus.PENDING_SHIPMENT.value().equals(latestOrder.getStatus())) {
                PaymentEntity latestPayment = paymentMapper.selectByIdForUpdate(payment.getId());
                if (latestPayment != null && PaymentStatus.SUCCESS.value().equals(latestPayment.getStatus())) {
                    return result(latestPayment);
                }
            }
            throw new DomainException(409, "订单状态已变化，支付失败");
        }

        LocalDateTime paidAt = LocalDateTime.now();
        if (paymentMapper.transitionStatus(payment.getId(), userId, PaymentStatus.PENDING.value(),
                PaymentStatus.SUCCESS.value(), paidAt) != 1) {
            throw new DomainException(409, "支付单状态已变化，支付失败");
        }
        payment.setStatus(PaymentStatus.SUCCESS.value());
        payment.setPaidAt(paidAt);
        order.setStatus(OrderStatus.PENDING_SHIPMENT.value());
        return result(payment);
    }

    @Transactional
    public PaymentResult callback(String paymentNo, Long userId, BigDecimal amount, boolean success) {
        PaymentEntity payment = ownedPayment(paymentNo, userId);
        requireAmount(payment.getAmount(), amount);
        if (PaymentStatus.SUCCESS.value().equals(payment.getStatus()) || PaymentStatus.FAILED.value().equals(payment.getStatus())) return result(payment);
        if (success) return confirm(paymentNo, userId, amount, true);
        if (paymentMapper.transitionStatus(payment.getId(), userId, PaymentStatus.PENDING.value(),
                PaymentStatus.FAILED.value(), null) != 1) {
            PaymentEntity latest = paymentMapper.selectByIdForUpdate(payment.getId());
            if (latest != null && (PaymentStatus.SUCCESS.value().equals(latest.getStatus())
                    || PaymentStatus.FAILED.value().equals(latest.getStatus()))) return result(latest);
            throw new DomainException(409, "支付单状态已变化，支付失败回调未生效");
        }
        payment.setStatus(PaymentStatus.FAILED.value());
        return result(payment);
    }

    public PaymentResult get(String paymentNo, Long userId) { return result(ownedPayment(paymentNo, userId)); }

    private PaymentEntity ownedPayment(String paymentNo, Long userId) {
        PaymentEntity payment = paymentMapper.selectOne(new LambdaQueryWrapper<PaymentEntity>()
                .eq(PaymentEntity::getPaymentNo, paymentNo));
        if (payment == null) throw new DomainException(404, "支付单不存在：" + paymentNo);
        if (!userId.equals(payment.getUserId())) throw new DomainException(403, "无权访问其他用户的支付单");
        return payment;
    }

    private OrderEntity ownedOrder(String orderNo, Long userId) {
        OrderEntity order = orderMapper.selectOne(new LambdaQueryWrapper<OrderEntity>()
                .eq(OrderEntity::getOrderNo, orderNo));
        if (order == null) throw new DomainException(404, "订单不存在：" + orderNo);
        if (!userId.equals(order.getUserId())) throw new DomainException(403, "无权访问其他用户的订单");
        return order;
    }

    private void requireAmount(BigDecimal expected, BigDecimal actual) {
        if (actual == null || expected == null || expected.compareTo(actual) != 0) {
            throw new DomainException(400, "支付金额与订单金额不一致");
        }
    }

    private PaymentResult result(PaymentEntity payment) {
        return new PaymentResult(payment.getPaymentNo(), payment.getOrderNo(), payment.getAmount(), payment.getStatus());
    }
}
