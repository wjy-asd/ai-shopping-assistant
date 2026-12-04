package com.example.aixiaogou.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class ObservabilityMetrics {
    private final MeterRegistry registry;
    public ObservabilityMetrics(MeterRegistry registry) { this.registry = registry; }
    public void toolCalled(String name, boolean success) {
        Counter.builder("aixiaogou.ai.tool.calls").tag("tool", name).register(registry).increment();
        if (!success) Counter.builder("aixiaogou.ai.tool.failures").tag("tool", name).register(registry).increment();
    }
    public void checkout(boolean success) { Counter.builder("aixiaogou.checkout").tag("result", success ? "success" : "failure").register(registry).increment(); }
    public void payment(boolean success) { Counter.builder("aixiaogou.payment").tag("result", success ? "success" : "failure").register(registry).increment(); }
    public void rag(boolean fallback) { Counter.builder("aixiaogou.rag.queries").register(registry).increment(); if (fallback) Counter.builder("aixiaogou.rag.fallback").register(registry).increment(); }
    public void redisFallback() { Counter.builder("aixiaogou.redis.fallback").register(registry).increment(); }
    public void redisHit() { Counter.builder("aixiaogou.redis.hit").register(registry).increment(); }
    public void redisMiss() { Counter.builder("aixiaogou.redis.miss").register(registry).increment(); }
    public void mqConsumed(boolean success) { Counter.builder("aixiaogou.rabbitmq.consumed").tag("result", success ? "success" : "failure").register(registry).increment(); }
    public void outboxPublished(boolean success) { Counter.builder("aixiaogou.outbox.published").tag("result", success ? "success" : "failure").register(registry).increment(); }
    public void outboxRetry() { Counter.builder("aixiaogou.outbox.retries").register(registry).increment(); }
    public void outboxDead() { Counter.builder("aixiaogou.outbox.dead").register(registry).increment(); }
}
