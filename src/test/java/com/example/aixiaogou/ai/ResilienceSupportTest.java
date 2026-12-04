package com.example.aixiaogou.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class ResilienceSupportTest {
    @Test
    void retriesReadOnlyExternalOperationOnce() {
        try (ResilienceSupport support = new ResilienceSupport(true, Duration.ofSeconds(1), 2)) {
            AtomicInteger calls = new AtomicInteger();
            String result = support.execute(() -> {
                if (calls.incrementAndGet() == 1) throw new IllegalStateException("temporary");
                return "ok";
            });
            assertEquals("ok", result);
            assertEquals(2, calls.get());
        }
    }

    @Test
    void llmStyleNoRetryDoesNotRepeatFailedOperation() {
        try (ResilienceSupport support = new ResilienceSupport(false, Duration.ofSeconds(1), 1)) {
            AtomicInteger calls = new AtomicInteger();
            assertThrows(RuntimeException.class, () -> support.execute(() -> {
                calls.incrementAndGet();
                throw new IllegalStateException("provider unavailable");
            }));
            assertEquals(1, calls.get());
        }
    }
}
