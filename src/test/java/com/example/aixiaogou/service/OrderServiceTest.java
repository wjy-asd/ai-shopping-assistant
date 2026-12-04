package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.entity.CartEntity;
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
import com.example.aixiaogou.entity.CheckoutIdempotencyEntity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock OrderMapper orderMapper;
    @Mock OrderItemMapper orderItemMapper;
    @Mock CartService cartService;
    @Mock LogisticsMapper logisticsMapper;
    @Mock ProductMapper productMapper;
    @Mock PaymentMapper paymentMapper;
    @Mock CheckoutIdempotencyMapper checkoutIdempotencyMapper;
    @Mock OrderEventOutboxService orderEventOutboxService;
    @InjectMocks OrderService orderService;

    @Test
    void checkoutCreatesOrderAndLogistics() {
        when(cartService.listByUser(1L)).thenReturn(cart(5L, 2));
        when(productMapper.selectById(5L)).thenReturn(product(5L, 10));
        when(productMapper.decrementStockIfEnough(5L, 2)).thenReturn(1);
        Map<String, Object> result = orderService.checkout(1L);

        assertNotNull(result.get("orderNo"));
        verify(orderMapper).insert(any(OrderEntity.class));
        verify(logisticsMapper).insert(any(LogisticsEntity.class));
        verify(cartService).clear(1L);
        verify(orderEventOutboxService).appendOrderCreated(anyString(), eq(1L), any(BigDecimal.class), any(), any());
    }

    @Test
    void checkoutStockFailureDoesNotWriteOrder() {
        when(cartService.listByUser(1L)).thenReturn(cart(5L, 2));
        when(productMapper.selectById(5L)).thenReturn(product(5L, 1));

        assertThrows(DomainException.class, () -> orderService.checkout(1L));
        verify(orderMapper, never()).insert(any(OrderEntity.class));
        verify(logisticsMapper, never()).insert(any(LogisticsEntity.class));
        verifyNoInteractions(orderEventOutboxService);
    }

    @Test
    void atomicStockUpdateFailureAbortsBeforeLogistics() {
        when(cartService.listByUser(1L)).thenReturn(cart(5L, 2));
        when(productMapper.selectById(5L)).thenReturn(product(5L, 2));
        when(productMapper.decrementStockIfEnough(5L, 2)).thenReturn(0);

        assertThrows(DomainException.class, () -> orderService.checkout(1L));
        verify(orderMapper).insert(any(OrderEntity.class));
        verify(logisticsMapper, never()).insert(any(LogisticsEntity.class));
        verify(cartService, never()).clear(1L);
    }

    @Test
    void cannotCancelAnotherUsersOrder() {
        OrderEntity order = order("ORD-2", 2L, "待发货");
        when(orderMapper.selectOne(any())).thenReturn(order);

        DomainException error = assertThrows(DomainException.class,
                () -> orderService.cancel(1L, "ORD-2"));

        assertEquals(403, error.getStatus());
        verify(orderMapper, never()).transitionStatus(anyLong(), anyLong(), anyString(), anyString());
    }

    @Test
    void cancelRestoresStockAndLogistics() {
        OrderEntity order = order("ORD-1", 1L, "待支付");
        OrderItemEntity item = new OrderItemEntity();
        item.setProductId(5L);
        item.setQuantity(2);
        LogisticsEntity logistics = new LogisticsEntity();
        when(orderMapper.selectOne(any())).thenReturn(order);
        when(orderMapper.transitionStatus(1L, 1L, "待支付", "已取消")).thenReturn(1);
        when(paymentMapper.cancelUnpaidByOrderNo("ORD-1", 1L, "待支付", "支付失败", "已取消"))
                .thenReturn(1);
        when(orderItemMapper.selectList(any())).thenReturn(List.of(item));
        when(productMapper.incrementStock(5L, 2)).thenReturn(1);
        when(logisticsMapper.selectOne(any())).thenReturn(logistics);
        when(logisticsMapper.updateById(logistics)).thenReturn(1);

        Map<String, Object> result = orderService.cancel(1L, "ORD-1");

        assertEquals("已取消", order.getStatus());
        assertEquals("已取消", logistics.getStatus());
        assertEquals(false, result.get("idempotentReplay"));
        verify(productMapper).incrementStock(5L, 2);
        verify(logisticsMapper).updateById(logistics);
    }

    @Test
    void paidOrderCannotBeCancelledWithoutRefundFlow() {
        when(orderMapper.selectOne(any())).thenReturn(order("ORD-PAID", 1L, "待发货"));

        DomainException error = assertThrows(DomainException.class,
                () -> orderService.cancel(1L, "ORD-PAID"));

        assertEquals(400, error.getStatus());
        verify(orderMapper, never()).transitionStatus(anyLong(), anyLong(), anyString(), anyString());
        verifyNoInteractions(paymentMapper, orderItemMapper, productMapper, logisticsMapper);
    }

    @Test
    void repeatedCancellationIsIdempotentAndDoesNotRestoreStockAgain() {
        when(orderMapper.selectOne(any())).thenReturn(order("ORD-CANCELLED", 1L, "已取消"));

        Map<String, Object> result = orderService.cancel(1L, "ORD-CANCELLED");

        assertEquals(true, result.get("idempotentReplay"));
        verify(orderMapper, never()).transitionStatus(anyLong(), anyLong(), anyString(), anyString());
        verifyNoInteractions(paymentMapper, orderItemMapper, productMapper, logisticsMapper);
    }

    @Test
    void losingCancellationRaceDoesNotRestoreStock() {
        OrderEntity order = order("ORD-RACE", 1L, "待支付");
        OrderEntity paid = order("ORD-RACE", 1L, "待发货");
        when(orderMapper.selectOne(any())).thenReturn(order);
        when(orderMapper.transitionStatus(1L, 1L, "待支付", "已取消")).thenReturn(0);
        when(orderMapper.selectByIdForUpdate(1L)).thenReturn(paid);

        DomainException error = assertThrows(DomainException.class,
                () -> orderService.cancel(1L, "ORD-RACE"));

        assertEquals(409, error.getStatus());
        verifyNoInteractions(paymentMapper, orderItemMapper, productMapper, logisticsMapper);
    }

    @Test
    void inventoryRestoreFailureAbortsCancellationTransaction() {
        OrderEntity order = order("ORD-ROLLBACK", 1L, "待支付");
        OrderItemEntity item = new OrderItemEntity();
        item.setProductId(5L); item.setQuantity(2);
        when(orderMapper.selectOne(any())).thenReturn(order);
        when(orderMapper.transitionStatus(1L, 1L, "待支付", "已取消")).thenReturn(1);
        when(paymentMapper.cancelUnpaidByOrderNo("ORD-ROLLBACK", 1L, "待支付", "支付失败", "已取消"))
                .thenReturn(1);
        when(orderItemMapper.selectList(any())).thenReturn(List.of(item));
        when(productMapper.incrementStock(5L, 2)).thenReturn(0);

        assertThrows(IllegalStateException.class, () -> orderService.cancel(1L, "ORD-ROLLBACK"));
        verify(logisticsMapper, never()).updateById(any(LogisticsEntity.class));
    }

    @Test
    void repeatedCheckoutWithSameKeyReturnsExistingOrder() {
        CheckoutIdempotencyEntity previous = new CheckoutIdempotencyEntity();
        previous.setOrderNo("ORD-REPLAY");
        previous.setTotalAmount(BigDecimal.TEN);
        previous.setPaymentNo("PAY-REPLAY");
        when(checkoutIdempotencyMapper.selectOne(any())).thenReturn(previous);

        OrderService service = new OrderService(orderMapper, orderItemMapper, cartService, logisticsMapper,
                productMapper, null, null, checkoutIdempotencyMapper);
        Map<String, Object> result = service.checkout(1L, "request-1");

        assertEquals("ORD-REPLAY", result.get("orderNo"));
        assertEquals(true, result.get("idempotentReplay"));
        verifyNoInteractions(cartService, orderMapper, productMapper, logisticsMapper);
    }

    private Map<String, Object> cart(long productId, int quantity) {
        return Map.of("items", List.of(Map.of("productId", productId, "productName", "测试商品",
                        "price", BigDecimal.TEN, "quantity", quantity, "subtotal", BigDecimal.valueOf(quantity * 10L))),
                "totalQuantity", quantity, "totalAmount", BigDecimal.valueOf(quantity * 10L));
    }

    private ProductEntity product(long id, int stock) {
        ProductEntity product = new ProductEntity();
        product.setId(id);
        product.setName("测试商品");
        product.setPrice(BigDecimal.TEN);
        product.setStock(stock);
        return product;
    }

    private OrderEntity order(String orderNo, long userId, String status) {
        OrderEntity order = new OrderEntity();
        order.setId(1L);
        order.setOrderNo(orderNo);
        order.setUserId(userId);
        order.setStatus(status);
        order.setTotalAmount(BigDecimal.TEN);
        return order;
    }
}
