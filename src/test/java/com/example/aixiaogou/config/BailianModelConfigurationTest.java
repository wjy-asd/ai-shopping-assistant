package com.example.aixiaogou.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.aixiaogou.ai.Assistant;
import com.example.aixiaogou.ai.PromptAssistant;
import com.example.aixiaogou.ai.RagAssistant;
import com.example.aixiaogou.ai.SeparateChatAssistant;
import dev.langchain4j.service.spring.AiService;
import org.junit.jupiter.api.Test;

class BailianModelConfigurationTest {

    @Test
    void everyAssistantUsesTheSingleProtectedChatModel() {
        assertChatModel(Assistant.class);
        assertChatModel(PromptAssistant.class);
        assertChatModel(RagAssistant.class);
        assertChatModel(SeparateChatAssistant.class);
    }

    private void assertChatModel(Class<?> assistantType) {
        assertEquals("resilientOpenAiChatModel",
                assistantType.getAnnotation(AiService.class).chatModel(), assistantType.getSimpleName());
    }
}
