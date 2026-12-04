package com.example.aixiaogou.service;

import java.util.concurrent.ConcurrentHashMap;

import com.example.aixiaogou.common.DomainException;
import org.springframework.stereotype.Service;

/**
 * Bridges an authenticated HTTP chat request to LangChain4j tools by memory id.
 * Tool execution may move to another thread, so security decisions must not
 * depend on inheriting the controller's ThreadLocal values.
 */
@Service
public class AiChatRequestContextService {

    public record Context(long userId, String memoryId, String requestId, String memoryKey) {
    }

    private final ConcurrentHashMap<String, Context> active = new ConcurrentHashMap<>();

    public Context open(long userId, String memoryId, String requestId) {
        if (userId <= 0 || memoryId == null || memoryId.isBlank()
                || requestId == null || requestId.isBlank()) {
            throw new DomainException(401, "AI 请求缺少认证上下文");
        }
        String normalizedMemoryId = memoryId.trim();
        String memoryKey = userId + ":" + normalizedMemoryId;
        Context context = new Context(userId, normalizedMemoryId, requestId, memoryKey);
        if (active.putIfAbsent(memoryKey, context) != null) {
            throw new DomainException(409, "同一会话已有请求正在处理");
        }
        return context;
    }

    public Context require(String memoryKey) {
        Context context = memoryKey == null ? null : active.get(memoryKey);
        if (context == null) {
            throw new DomainException(401, "AI 工具缺少有效的认证请求上下文");
        }
        return context;
    }

    public void close(Context context) {
        if (context != null) active.remove(context.memoryKey(), context);
    }
}
