package com.example.aixiaogou.integration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.aixiaogou.ai.Assistant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

@SpringBootTest(properties = {
        "ai.memory.store=in-memory",
        "ai.rag.vector-store=in-memory",
        "mq.enabled=false"
})
@EnabledIfEnvironmentVariable(named = "P001_REAL_BAILIAN_MODEL_TEST", matches = "true")
class RealBailianChatModelSmokeTest {

    @Autowired
    Assistant assistant;

    @Autowired
    Environment environment;

    @Test
    void configuredBailianChatModelReturnsChineseText() {
        assertTrue(environment.getProperty("langchain4j.open-ai.chat-model.base-url", "")
                .contains("dashscope.aliyuncs.com"));
        assertTrue(environment.getProperty("langchain4j.open-ai.chat-model.model-name", "")
                .equals("qwen4-max"));

        String answer = assistant.chat("只回复四个汉字：连接成功");
        assertFalse(answer == null || answer.isBlank());
        assertTrue(answer.contains("连接成功"), answer);
    }
}
