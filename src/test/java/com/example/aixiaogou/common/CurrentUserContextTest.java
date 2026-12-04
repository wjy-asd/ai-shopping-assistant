package com.example.aixiaogou.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class CurrentUserContextTest {

    @AfterEach
    void clear() {
        CurrentUserContext.clear();
    }

    @Test
    void clearRemovesUserForTheNextRequest() {
        CurrentUserContext.setUserId(9L);
        assertEquals(9L, CurrentUserContext.getUserId());
        CurrentUserContext.clear();
        assertThrows(DomainException.class, CurrentUserContext::getUserId);
    }

    @Test
    void memoryKeyIncludesCurrentUserAndOriginalMemoryId() {
        CurrentUserContext.setUserId(1L);
        assertEquals("1:chat-001", CurrentUserContext.memoryKey("chat-001"));
        CurrentUserContext.setUserId(2L);
        assertEquals("2:chat-001", CurrentUserContext.memoryKey("chat-001"));
    }

    @Test
    void userIdDoesNotLeakAcrossThreads() throws InterruptedException {
        CurrentUserContext.setUserId(7L);
        AtomicLong otherThreadUser = new AtomicLong();
        AtomicReference<Throwable> threadFailure = new AtomicReference<>();
        Thread request = new Thread(() -> {
            try {
                assertThrows(DomainException.class, CurrentUserContext::getUserId);
                otherThreadUser.set(-1L);
                CurrentUserContext.setUserId(8L);
                assertEquals(8L, CurrentUserContext.getUserId());
            } catch (Throwable failure) {
                threadFailure.set(failure);
            } finally {
                CurrentUserContext.clear();
            }
        });
        request.start();
        request.join();

        assertNull(threadFailure.get());
        assertEquals(-1L, otherThreadUser.get());
        assertEquals(7L, CurrentUserContext.getUserId());
    }

    @Test
    void memoryKeyRejectsMissingIdentity() {
        assertThrows(DomainException.class, () -> CurrentUserContext.memoryKey("chat-001"));
    }
}
