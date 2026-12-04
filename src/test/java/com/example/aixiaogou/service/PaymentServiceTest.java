package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.entity.OrderEntity;
import com.example.aixiaogou.entity.PaymentEntity;
import com.example.aixiaogou.mapper.OrderMapper;
import com.example.aixiaogou.mapper.PaymentMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {
    @Mock PaymentMapper paymentMapper;
    @Mock OrderMapper orderMapper;
    @InjectMocks PaymentService paymentService;

    @Test
    void createPaymentValidatesOwnerAndAmount() {
        when(orderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(order("ORD-1", 7L, "待支付"));
        PaymentService service = paymentService;
        assertEquals("待支付", service.create("ORD-1", 7L, BigDecimal.TEN).status());
        verify(paymentMapper).insert(any(PaymentEntity.class));
        assertThrows(DomainException.class, () -> service.create("ORD-1", 7L, BigDecimal.ONE));
    }

    @Test
    void paymentRequiresExplicitConfirmationAndMovesOrderToShipping() {
        PaymentEntity payment = payment("PAY-1", "ORD-1", 7L, "待支付");
        OrderEntity order = order("ORD-1", 7L, "待支付");
        when(paymentMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(payment);
        when(orderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(order);
        when(orderMapper.transitionStatus(1L, 7L, "待支付", "待发货")).thenReturn(1);
        when(paymentMapper.transitionStatus(eq(1L), eq(7L), eq("待支付"), eq("已支付"), any()))
                .thenReturn(1);
        assertThrows(DomainException.class, () -> paymentService.confirm("PAY-1", 7L, BigDecimal.TEN, false));
        assertEquals("已支付", paymentService.confirm("PAY-1", 7L, BigDecimal.TEN, true).status());
        assertEquals("待发货", order.getStatus());
        verify(orderMapper).transitionStatus(1L, 7L, "待支付", "待发货");
    }

    @Test
    void repeatedPaymentAndCallbackAreIdempotent() {
        PaymentEntity payment = payment("PAY-1", "ORD-1", 7L, "已支付");
        when(paymentMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(payment);
        assertEquals("已支付", paymentService.confirm("PAY-1", 7L, BigDecimal.TEN, true).status());
        assertEquals("已支付", paymentService.callback("PAY-1", 7L, BigDecimal.TEN, true).status());
        verify(paymentMapper, never()).transitionStatus(anyLong(), anyLong(), anyString(), anyString(), any());
    }

    @Test
    void cancelledOrderCannotBePaid() {
        PaymentEntity payment = payment("PAY-C", "ORD-C", 7L, "已取消");
        when(paymentMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(payment);

        DomainException error = assertThrows(DomainException.class,
                () -> paymentService.confirm("PAY-C", 7L, BigDecimal.TEN, true));

        assertEquals(409, error.getStatus());
        verifyNoInteractions(orderMapper);
    }

    @Test
    void losingPaymentRaceToCancellationDoesNotMarkPaymentSuccessful() {
        PaymentEntity payment = payment("PAY-RACE", "ORD-RACE", 7L, "待支付");
        OrderEntity pending = order("ORD-RACE", 7L, "待支付");
        OrderEntity cancelled = order("ORD-RACE", 7L, "已取消");
        when(paymentMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(payment);
        when(orderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(pending);
        when(orderMapper.transitionStatus(1L, 7L, "待支付", "待发货")).thenReturn(0);
        when(orderMapper.selectByIdForUpdate(1L)).thenReturn(cancelled);

        DomainException error = assertThrows(DomainException.class,
                () -> paymentService.confirm("PAY-RACE", 7L, BigDecimal.TEN, true));

        assertEquals(409, error.getStatus());
        verify(paymentMapper, never()).transitionStatus(anyLong(), anyLong(), anyString(), anyString(), any());
    }

    @Test
    void paymentRowTransitionFailureAbortsOrderTransitionTransaction() {
        PaymentEntity payment = payment("PAY-ROLLBACK", "ORD-ROLLBACK", 7L, "待支付");
        when(paymentMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(payment);
        when(orderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(order("ORD-ROLLBACK", 7L, "待支付"));
        when(orderMapper.transitionStatus(1L, 7L, "待支付", "待发货")).thenReturn(1);
        when(paymentMapper.transitionStatus(eq(1L), eq(7L), eq("待支付"), eq("已支付"), any()))
                .thenReturn(0);

        assertThrows(DomainException.class,
                () -> paymentService.confirm("PAY-ROLLBACK", 7L, BigDecimal.TEN, true));
    }

    private OrderEntity order(String no, long userId, String status) {
        OrderEntity order = new OrderEntity(); order.setId(1L); order.setOrderNo(no); order.setUserId(userId);
        order.setStatus(status); order.setTotalAmount(BigDecimal.TEN); return order;
    }
    private PaymentEntity payment(String no, String orderNo, long userId, String status) {
        PaymentEntity payment = new PaymentEntity(); payment.setId(1L); payment.setPaymentNo(no); payment.setOrderNo(orderNo);
        payment.setUserId(userId); payment.setAmount(BigDecimal.TEN); payment.setStatus(status); return payment;
    }
}
