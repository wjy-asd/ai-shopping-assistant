package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.example.aixiaogou.common.DomainException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Uses a dedicated MySQL schema supplied by the caller. It must never point at the business schema.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "P001_MYSQL_CONCURRENCY_TEST", matches = "true")
class OrderPaymentConcurrencyMySqlTest {

    private static final long USER_ID = 7001L;
    private static final long PRODUCT_ID = 8001L;
    private static final BigDecimal AMOUNT = new BigDecimal("20.00");

    @Autowired OrderService orderService;
    @Autowired PaymentService paymentService;
    @Autowired CartService cartService;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void resetSchemaData() {
        String schema = jdbc.queryForObject("SELECT DATABASE()", String.class);
        if (schema == null || !schema.startsWith("ai_xiaogou_p0_")) {
            throw new IllegalStateException("Refusing concurrency test outside an isolated ai_xiaogou_p0_* schema");
        }
        for (String table : new String[]{"ai_confirmation_challenge", "order_event_outbox", "checkout_idempotency", "ai_tool_audit",
                "mq_consumed_event", "payment_order", "logistics", "order_item", "orders", "cart", "product", "app_user"}) {
            jdbc.update("DELETE FROM " + table);
        }
        jdbc.update("INSERT INTO app_user(id,username,display_name,password_hash,created_at) VALUES (?,?,?,?,NOW())",
                USER_ID, "p0-user", "P0 Test", "not-used");
    }

    @Test
    void concurrentCancellationRestoresInventoryExactlyOnce() throws Exception {
        seedPendingOrder("ORD-CANCEL-RACE", "PAY-CANCEL-RACE", PRODUCT_ID, 8);
        CyclicBarrier start = new CyclicBarrier(2);

        Object[] outcomes = race(
                () -> invokeAfter(start, () -> orderService.cancel(USER_ID, "ORD-CANCEL-RACE")),
                () -> invokeAfter(start, () -> orderService.cancel(USER_ID, "ORD-CANCEL-RACE")));

        assertTrue(outcomes[0] instanceof Map);
        assertTrue(outcomes[1] instanceof Map);
        long replays = java.util.Arrays.stream(outcomes)
                .map(Map.class::cast).filter(result -> Boolean.TRUE.equals(result.get("idempotentReplay"))).count();
        assertEquals(1, replays);
        assertEquals("已取消", scalar("SELECT status FROM orders WHERE order_no='ORD-CANCEL-RACE'", String.class));
        assertEquals("已取消", scalar("SELECT status FROM payment_order WHERE payment_no='PAY-CANCEL-RACE'", String.class));
        assertEquals(10, scalar("SELECT stock FROM product WHERE id=" + PRODUCT_ID, Integer.class));
    }

    @Test
    void paymentAndCancellationCommitOnlyOneLegalOutcome() throws Exception {
        seedPendingOrder("ORD-PAY-CANCEL", "PAY-PAY-CANCEL", PRODUCT_ID, 8);
        CyclicBarrier start = new CyclicBarrier(2);

        Object[] outcomes = race(
                () -> invokeAfter(start, () -> paymentService.confirm("PAY-PAY-CANCEL", USER_ID, AMOUNT, true)),
                () -> invokeAfter(start, () -> orderService.cancel(USER_ID, "ORD-PAY-CANCEL")));

        assertEquals(1, java.util.Arrays.stream(outcomes).filter(value -> !(value instanceof DomainException)).count());
        assertEquals(1, java.util.Arrays.stream(outcomes).filter(DomainException.class::isInstance).count());
        String orderStatus = scalar("SELECT status FROM orders WHERE order_no='ORD-PAY-CANCEL'", String.class);
        String paymentStatus = scalar("SELECT status FROM payment_order WHERE payment_no='PAY-PAY-CANCEL'", String.class);
        int stock = scalar("SELECT stock FROM product WHERE id=" + PRODUCT_ID, Integer.class);
        assertTrue(("待发货".equals(orderStatus) && "已支付".equals(paymentStatus) && stock == 8)
                || ("已取消".equals(orderStatus) && "已取消".equals(paymentStatus) && stock == 10));
    }

    @Test
    void repeatedCancellationDoesNotRestoreInventoryTwice() {
        seedPendingOrder("ORD-CANCEL-TWICE", "PAY-CANCEL-TWICE", PRODUCT_ID, 8);

        Map<String, Object> first = orderService.cancel(USER_ID, "ORD-CANCEL-TWICE");
        Map<String, Object> second = orderService.cancel(USER_ID, "ORD-CANCEL-TWICE");

        assertEquals(false, first.get("idempotentReplay"));
        assertEquals(true, second.get("idempotentReplay"));
        assertEquals(10, scalar("SELECT stock FROM product WHERE id=" + PRODUCT_ID, Integer.class));
    }

    @Test
    void repeatedPaymentIsIdempotentAndDoesNotTouchInventory() {
        seedPendingOrder("ORD-PAY-TWICE", "PAY-PAY-TWICE", PRODUCT_ID, 8);

        assertEquals("已支付", paymentService.confirm("PAY-PAY-TWICE", USER_ID, AMOUNT, true).status());
        assertEquals("已支付", paymentService.confirm("PAY-PAY-TWICE", USER_ID, AMOUNT, true).status());

        assertEquals("待发货", scalar("SELECT status FROM orders WHERE order_no='ORD-PAY-TWICE'", String.class));
        assertEquals("已支付", scalar("SELECT status FROM payment_order WHERE payment_no='PAY-PAY-TWICE'", String.class));
        assertEquals(8, scalar("SELECT stock FROM product WHERE id=" + PRODUCT_ID, Integer.class));
    }

    @Test
    void inventoryRestoreFailureRollsBackOrderAndPaymentCancellation() {
        seedPendingOrder("ORD-ROLLBACK", "PAY-ROLLBACK", PRODUCT_ID, 8);
        jdbc.update("UPDATE order_item SET product_id=? WHERE order_id=(SELECT id FROM orders WHERE order_no=?)",
                999999L, "ORD-ROLLBACK");

        assertThrows(IllegalStateException.class, () -> orderService.cancel(USER_ID, "ORD-ROLLBACK"));

        assertEquals("待支付", scalar("SELECT status FROM orders WHERE order_no='ORD-ROLLBACK'", String.class));
        assertEquals("待支付", scalar("SELECT status FROM payment_order WHERE payment_no='PAY-ROLLBACK'", String.class));
        assertEquals(8, scalar("SELECT stock FROM product WHERE id=" + PRODUCT_ID, Integer.class));
    }

    @Test
    void normalCheckoutThenCancellationAndPaymentFlowsRemainAvailable() {
        insertProduct(PRODUCT_ID, 10);
        cartService.add(USER_ID, PRODUCT_ID, 2);
        Map<String, Object> cancelledOrder = orderService.checkout(USER_ID, "mysql-normal-cancel");
        assertEquals(8, scalar("SELECT stock FROM product WHERE id=" + PRODUCT_ID, Integer.class));
        orderService.cancel(USER_ID, (String) cancelledOrder.get("orderNo"));
        assertEquals(10, scalar("SELECT stock FROM product WHERE id=" + PRODUCT_ID, Integer.class));

        cartService.add(USER_ID, PRODUCT_ID, 2);
        Map<String, Object> paidOrder = orderService.checkout(USER_ID, "mysql-normal-pay");
        paymentService.confirm((String) paidOrder.get("paymentNo"), USER_ID,
                (BigDecimal) paidOrder.get("totalAmount"), true);
        assertEquals("待发货", scalar("SELECT status FROM orders WHERE order_no=?", String.class,
                paidOrder.get("orderNo")));
        assertThrows(DomainException.class,
                () -> orderService.cancel(USER_ID, (String) paidOrder.get("orderNo")));
        assertEquals(8, scalar("SELECT stock FROM product WHERE id=" + PRODUCT_ID, Integer.class));
    }

    private void seedPendingOrder(String orderNo, String paymentNo, long productId, int currentStock) {
        insertProduct(productId, currentStock);
        jdbc.update("INSERT INTO orders(order_no,user_id,total_amount,status,created_at) VALUES (?,?,?,?,NOW())",
                orderNo, USER_ID, AMOUNT, "待支付");
        Long orderId = scalar("SELECT id FROM orders WHERE order_no=?", Long.class, orderNo);
        jdbc.update("INSERT INTO order_item(order_id,product_id,product_name,price,quantity,subtotal) VALUES (?,?,?,?,?,?)",
                orderId, productId, "并发测试商品", BigDecimal.TEN, 2, AMOUNT);
        jdbc.update("INSERT INTO payment_order(payment_no,order_no,user_id,amount,status,created_at) VALUES (?,?,?,?,?,NOW())",
                paymentNo, orderNo, USER_ID, AMOUNT, "待支付");
        jdbc.update("INSERT INTO logistics(order_no,user_id,status,location,updated_at) VALUES (?,?,?,?,NOW())",
                orderNo, USER_ID, "已下单", "隔离测试库");
    }

    private void insertProduct(long productId, int stock) {
        jdbc.update("INSERT INTO product(id,name,category,price,stock,description) VALUES (?,?,?,?,?,?)",
                productId, "并发测试商品", "测试", BigDecimal.TEN, stock, "仅用于隔离测试库");
    }

    private Object invokeAfter(CyclicBarrier barrier, Callable<Object> action) throws Exception {
        barrier.await();
        try {
            return action.call();
        } catch (DomainException ex) {
            return ex;
        }
    }

    private Object[] race(Callable<Object> first, Callable<Object> second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Object> left = executor.submit(first);
            Future<Object> right = executor.submit(second);
            return new Object[]{left.get(), right.get()};
        } finally {
            executor.shutdownNow();
        }
    }

    private <T> T scalar(String sql, Class<T> type, Object... args) {
        return jdbc.queryForObject(sql, type, args);
    }
}
