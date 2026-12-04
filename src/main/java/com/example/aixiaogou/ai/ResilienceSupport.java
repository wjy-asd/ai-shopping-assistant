package com.example.aixiaogou.ai;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;

/** 外部模型调用的最小 resilience 边界；失败只返回异常，不伪造业务结果。 */
final class ResilienceSupport implements AutoCloseable {
    private final CircuitBreaker circuitBreaker = CircuitBreaker.of("ai-model",
            CircuitBreakerConfig.custom().failureRateThreshold(50).minimumNumberOfCalls(5)
                    .slidingWindowSize(10).waitDurationInOpenState(Duration.ofSeconds(20)).build());
    private final Retry retry;
    private final TimeLimiter timeLimiter;
    private final ExecutorService executor = Executors.newCachedThreadPool(r -> {
        Thread thread = new Thread(r, "ai-model-resilience");
        thread.setDaemon(true);
        return thread;
    });

    ResilienceSupport(boolean retryExternalRead) {
        this(retryExternalRead, Duration.ofSeconds(30), retryExternalRead ? 2 : 1);
    }

    ResilienceSupport(boolean retryExternalRead, Duration timeout, int maxAttempts) {
        retry = Retry.of("ai-model", RetryConfig.custom()
                .maxAttempts(maxAttempts)
                .waitDuration(Duration.ofMillis(200))
                .retryExceptions(RuntimeException.class).build());
        timeLimiter = TimeLimiter.of(TimeLimiterConfig.custom()
                .timeoutDuration(timeout).cancelRunningFuture(true).build());
    }

    <T> T execute(Supplier<T> operation) {
        Supplier<T> guarded = CircuitBreaker.decorateSupplier(circuitBreaker,
                Retry.decorateSupplier(retry, operation));
        try {
            return timeLimiter.executeFutureSupplier(() -> CompletableFuture.supplyAsync(guarded, executor));
        } catch (Exception ex) {
            Throwable cause = ex instanceof CompletionException && ex.getCause() != null ? ex.getCause() : ex;
            throw new IllegalStateException("AI 外部服务暂不可用（已执行超时/熔断保护）", cause);
        }
    }

    @Override
    public void close() { executor.shutdownNow(); }
}
