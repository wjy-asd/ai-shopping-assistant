package com.example.aixiaogou.ai;

import java.util.List;
import java.util.Set;

import com.example.aixiaogou.common.DomainException;
import dev.langchain4j.exception.HttpException;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.exception.TimeoutException;
import dev.langchain4j.model.ModelProvider;
import dev.langchain4j.model.chat.Capability;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.chat.response.ChatResponse;

/** LLM 只做超时/熔断，不自动重试包含 Tool Calling 的请求。 */
public final class ResilientChatLanguageModel implements ChatLanguageModel, AutoCloseable {
    private final ChatLanguageModel delegate;
    private final ResilienceSupport resilience = new ResilienceSupport(false);

    public ResilientChatLanguageModel(ChatLanguageModel delegate) { this.delegate = delegate; }

    @Override
    public ChatResponse doChat(ChatRequest request) {
        try {
            return resilience.execute(() -> delegate.doChat(request));
        } catch (RuntimeException ex) {
            throw mapProviderFailure(ex);
        }
    }

    private DomainException mapProviderFailure(RuntimeException failure) {
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < 10; depth++, cause = cause.getCause()) {
            if (cause instanceof RateLimitException) {
                return new DomainException(429, "AI 服务请求过于频繁，请稍后重试");
            }
            if (cause instanceof TimeoutException
                    || cause instanceof java.net.http.HttpTimeoutException
                    || cause instanceof java.net.SocketTimeoutException
                    || cause instanceof java.util.concurrent.TimeoutException) {
                return new DomainException(504, "AI 服务请求超时，请稍后重试");
            }
            if (cause instanceof HttpException http) {
                return switch (http.statusCode()) {
                    case 401 -> new DomainException(503, "AI 服务认证配置无效，请检查本地 Key 与地域");
                    case 403 -> new DomainException(503, "AI 服务权限或额度不足，请检查百炼控制台");
                    case 404 -> new DomainException(503, "AI 模型或接口地址不可用，请检查模型 ID 与 Base URL");
                    case 429 -> new DomainException(429, "AI 服务请求过于频繁，请稍后重试");
                    default -> new DomainException(503, "AI 服务暂不可用，请稍后重试");
                };
            }
        }
        return new DomainException(503, "AI 服务暂不可用，请稍后重试");
    }

    @Override public ChatRequestParameters defaultRequestParameters() { return delegate.defaultRequestParameters(); }
    @Override public List<ChatModelListener> listeners() { return delegate.listeners(); }
    @Override public ModelProvider provider() { return delegate.provider(); }
    @Override public Set<Capability> supportedCapabilities() { return delegate.supportedCapabilities(); }

    @Override public void close() { resilience.close(); }
}
