package com.example.aixiaogou.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.aixiaogou.common.DomainException;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.exception.HttpException;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.exception.TimeoutException;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import org.junit.jupiter.api.Test;

class ResilientChatLanguageModelTest {

    private final ChatRequest request = ChatRequest.builder()
            .messages(UserMessage.from("test"))
            .build();

    @Test
    void mapsProviderStatusWithoutLeakingProviderBody() {
        assertFailure(new HttpException(401, "secret provider body"), 503, "认证配置无效");
        assertFailure(new HttpException(403, "quota detail"), 503, "权限或额度不足");
        assertFailure(new HttpException(404, "model detail"), 503, "模型或接口地址不可用");
        assertFailure(new HttpException(500, "internal detail"), 503, "暂不可用");
    }

    @Test
    void mapsRateLimitAndTimeout() {
        assertFailure(new RateLimitException("rate detail"), 429, "请求过于频繁");
        assertFailure(new TimeoutException("timeout detail"), 504, "请求超时");
    }

    private void assertFailure(RuntimeException providerFailure, int status, String messagePart) {
        ChatLanguageModel delegate = mock(ChatLanguageModel.class);
        when(delegate.doChat(any(ChatRequest.class))).thenThrow(providerFailure);
        try (ResilientChatLanguageModel model = new ResilientChatLanguageModel(delegate)) {
            DomainException failure = assertThrows(DomainException.class, () -> model.doChat(request));
            assertEquals(status, failure.getStatus());
            org.junit.jupiter.api.Assertions.assertTrue(failure.getMessage().contains(messagePart));
            org.junit.jupiter.api.Assertions.assertFalse(failure.getMessage().contains("detail"));
            org.junit.jupiter.api.Assertions.assertFalse(failure.getMessage().contains("secret"));
        }
    }
}
