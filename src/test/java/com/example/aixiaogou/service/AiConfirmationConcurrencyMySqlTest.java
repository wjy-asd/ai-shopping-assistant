package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.example.aixiaogou.common.CurrentUserContext;
import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.dto.ConfirmationExecutionResult;
import com.example.aixiaogou.dto.ConfirmationView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "P001_MYSQL_CONCURRENCY_TEST", matches = "true")
class AiConfirmationConcurrencyMySqlTest {
    private static final long USER_ID = 7101L;
    private static final long OTHER_USER_ID = 7102L;
    private static final long PRODUCT_ID = 8101L;
    private static final long OTHER_PRODUCT_ID = 8102L;

    @Autowired JdbcTemplate jdbc;
    @Autowired CartService cartService;
    @Autowired AiConfirmationChallengeService challengeService;
    @Autowired AiTransactionConfirmationService transactionService;

    @BeforeEach
    void reset() {
        String schema = jdbc.queryForObject("SELECT DATABASE()", String.class);
        if (schema == null || !schema.startsWith("ai_xiaogou_p0_")) {
            throw new IllegalStateException("Refusing confirmation test outside ai_xiaogou_p0_* schema");
        }
        for (String table : new String[]{"ai_confirmation_challenge", "order_event_outbox", "checkout_idempotency",
                "payment_order", "logistics", "order_item", "orders", "cart", "product", "app_user"}) {
            jdbc.update("DELETE FROM " + table);
        }
        insertUser(USER_ID, "confirm-user");
        insertUser(OTHER_USER_ID, "other-user");
        insertProduct(PRODUCT_ID, "确认商品", "10.00", 10);
        insertProduct(OTHER_PRODUCT_ID, "并发新增商品", "6.00", 10);
    }

    @AfterEach
    void clearContext() { CurrentUserContext.clear(); }

    @Test
    void normalExecutionAndNetworkRetryReturnSameOrder() {
        cartService.add(USER_ID, PRODUCT_ID, 2);
        ConfirmationView view = issue("normal-request", "chat-a");

        ConfirmationExecutionResult first = transactionService.execute(view.challengeId(), USER_ID,
                "chat-a", view.nonce(), "execute-1");
        ConfirmationExecutionResult replay = transactionService.execute(view.challengeId(), USER_ID,
                "chat-a", view.nonce(), "execute-2");

        assertTrue(first.success());
        assertFalse(first.idempotentReplay());
        assertTrue(replay.idempotentReplay());
        assertEquals(first.data().get("orderNo"), replay.data().get("orderNo"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM orders", Integer.class));
        assertEquals(8, scalar("SELECT stock FROM product WHERE id=?", Integer.class, PRODUCT_ID));
    }

    @Test
    void concurrentExecutionCreatesOnlyOneOrder() throws Exception {
        cartService.add(USER_ID, PRODUCT_ID, 2);
        ConfirmationView view = issue("race-request", "chat-race");
        CyclicBarrier start = new CyclicBarrier(2);
        Object[] values = race(
                () -> after(start, () -> transactionService.execute(view.challengeId(), USER_ID,
                        "chat-race", view.nonce(), "race-1")),
                () -> after(start, () -> transactionService.execute(view.challengeId(), USER_ID,
                        "chat-race", view.nonce(), "race-2")));

        assertEquals(1, scalar("SELECT COUNT(*) FROM orders", Integer.class));
        long replays = java.util.Arrays.stream(values).map(ConfirmationExecutionResult.class::cast)
                .filter(ConfirmationExecutionResult::idempotentReplay).count();
        assertEquals(1, replays);
    }

    @Test
    void changedQuantityInvalidatesOldChallengeWithoutOrder() {
        cartService.add(USER_ID, PRODUCT_ID, 2);
        ConfirmationView view = issue("changed-request", "chat-change");
        Long cartId = scalar("SELECT id FROM cart WHERE user_id=?", Long.class, USER_ID);
        cartService.updateQuantity(USER_ID, cartId, 3);

        ConfirmationExecutionResult result = transactionService.execute(view.challengeId(), USER_ID,
                "chat-change", view.nonce(), "execute-change");

        assertFalse(result.success());
        assertEquals(0, scalar("SELECT COUNT(*) FROM orders", Integer.class));
        assertEquals("INVALIDATED", scalar("SELECT status FROM ai_confirmation_challenge WHERE challenge_id=?",
                String.class, view.challengeId()));
    }

    @Test
    void addedItemInvalidatesOldChallenge() {
        cartService.add(USER_ID, PRODUCT_ID, 1);
        ConfirmationView view = issue("add-request", "chat-add");
        cartService.add(USER_ID, OTHER_PRODUCT_ID, 1);
        ConfirmationExecutionResult result = transactionService.execute(view.challengeId(), USER_ID,
                "chat-add", view.nonce(), "execute-add");
        assertFalse(result.success());
        assertEquals(0, scalar("SELECT COUNT(*) FROM orders", Integer.class));
    }

    @Test
    void deletedItemInvalidatesOldChallenge() {
        cartService.add(USER_ID, PRODUCT_ID, 1);
        ConfirmationView view = issue("delete-request", "chat-delete");
        Long cartId = scalar("SELECT id FROM cart WHERE user_id=?", Long.class, USER_ID);
        cartService.remove(USER_ID, cartId);
        assertFalse(transactionService.execute(view.challengeId(), USER_ID,
                "chat-delete", view.nonce(), "execute-delete").success());
        assertEquals(0, scalar("SELECT COUNT(*) FROM orders", Integer.class));
    }

    @Test
    void changedPriceInvalidatesOldChallenge() {
        cartService.add(USER_ID, PRODUCT_ID, 1);
        ConfirmationView view = issue("price-request", "chat-price");
        jdbc.update("UPDATE product SET price=11.00 WHERE id=?", PRODUCT_ID);
        ConfirmationExecutionResult result = transactionService.execute(view.challengeId(), USER_ID,
                "chat-price", view.nonce(), "execute-price");
        assertFalse(result.success());
        assertEquals(0, scalar("SELECT COUNT(*) FROM orders", Integer.class));
    }

    @Test
    void expiredChallengeIsPersistedAndCannotExecute() {
        cartService.add(USER_ID, PRODUCT_ID, 1);
        ConfirmationView view = issue("expired-request", "chat-expired");
        jdbc.update("UPDATE ai_confirmation_challenge SET expires_at=DATE_SUB(NOW(), INTERVAL 1 SECOND) " +
                "WHERE challenge_id=?", view.challengeId());
        ConfirmationExecutionResult result = transactionService.execute(view.challengeId(), USER_ID,
                "chat-expired", view.nonce(), "execute-expired");
        assertFalse(result.success());
        assertEquals("EXPIRED", scalar("SELECT status FROM ai_confirmation_challenge WHERE challenge_id=?",
                String.class, view.challengeId()));
        assertEquals(0, scalar("SELECT COUNT(*) FROM orders", Integer.class));
    }

    @Test
    void crossUserAndCrossSessionAreRejected() {
        cartService.add(USER_ID, PRODUCT_ID, 1);
        ConfirmationView view = issue("owner-request", "chat-owner");
        assertThrows(DomainException.class, () -> transactionService.execute(view.challengeId(), OTHER_USER_ID,
                "chat-owner", view.nonce(), "wrong-user"));
        assertThrows(DomainException.class, () -> transactionService.execute(view.challengeId(), USER_ID,
                "chat-other", view.nonce(), "wrong-session"));
        assertEquals("PENDING", scalar("SELECT status FROM ai_confirmation_challenge WHERE challenge_id=?",
                String.class, view.challengeId()));
    }

    @Test
    void insufficientStockLeavesNoPartialOrder() {
        cartService.add(USER_ID, PRODUCT_ID, 2);
        ConfirmationView view = issue("stock-request", "chat-stock");
        jdbc.update("UPDATE product SET stock=1 WHERE id=?", PRODUCT_ID);
        assertFalse(transactionService.execute(view.challengeId(), USER_ID,
                "chat-stock", view.nonce(), "execute-stock").success());
        assertEquals(0, scalar("SELECT COUNT(*) FROM orders", Integer.class));
        assertEquals(0, scalar("SELECT COUNT(*) FROM order_item", Integer.class));
        assertEquals(2, scalar("SELECT quantity FROM cart WHERE user_id=?", Integer.class, USER_ID));
    }

    @Test
    void concurrentCartAddCannotEnterOrBeClearedByOldCheckout() throws Exception {
        cartService.add(USER_ID, PRODUCT_ID, 2);
        ConfirmationView view = issue("cart-race-request", "chat-cart-race");
        CyclicBarrier start = new CyclicBarrier(2);
        Object[] values = race(
                () -> after(start, () -> transactionService.execute(view.challengeId(), USER_ID,
                        "chat-cart-race", view.nonce(), "execute-cart-race")),
                () -> after(start, () -> cartService.add(USER_ID, OTHER_PRODUCT_ID, 1)));

        int orders = scalar("SELECT COUNT(*) FROM orders", Integer.class);
        assertTrue(orders == 0 || orders == 1);
        if (orders == 1) {
            assertEquals(0, scalar("SELECT COUNT(*) FROM order_item WHERE product_id=?", Integer.class, OTHER_PRODUCT_ID));
            assertEquals(1, scalar("SELECT quantity FROM cart WHERE user_id=? AND product_id=?",
                    Integer.class, USER_ID, OTHER_PRODUCT_ID));
        } else {
            assertTrue(values[0] instanceof ConfirmationExecutionResult);
            assertFalse(((ConfirmationExecutionResult) values[0]).success());
        }
    }

    private ConfirmationView issue(String requestId, String memoryId) {
        AiChatRequestContextService.Context context = new AiChatRequestContextService.Context(
                USER_ID, memoryId, requestId, USER_ID + ":" + memoryId);
        challengeService.issueCheckout(context);
        ConfirmationView view = challengeService.takeIssuedView(USER_ID, memoryId, requestId);
        assertNotNull(view);
        return view;
    }

    private void insertUser(long id, String username) {
        jdbc.update("INSERT INTO app_user(id,username,display_name,password_hash,created_at) VALUES (?,?,?,?,NOW())",
                id, username, username, "not-used");
    }

    private void insertProduct(long id, String name, String price, int stock) {
        jdbc.update("INSERT INTO product(id,name,category,price,stock,description) VALUES (?,?,?,?,?,?)",
                id, name, "测试", new BigDecimal(price), stock, "隔离测试");
    }

    private Object after(CyclicBarrier barrier, Callable<Object> callable) throws Exception {
        barrier.await();
        return callable.call();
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
