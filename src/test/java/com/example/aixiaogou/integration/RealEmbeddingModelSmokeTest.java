package com.example.aixiaogou.integration;

import static org.junit.jupiter.api.Assertions.*;

import dev.langchain4j.model.embedding.EmbeddingModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"ai.memory.store=in-memory", "ai.rag.vector-store=in-memory", "mq.enabled=false"})
@EnabledIfEnvironmentVariable(named = "P001_REAL_MODEL_TEST", matches = "true")
class RealEmbeddingModelSmokeTest {
    @Autowired EmbeddingModel embeddingModel;

    @Test
    void realConfiguredModelReturnsNonEmptyVector() {
        float[] vector = embeddingModel.embed("学生预算五百元，需要一款降噪耳机").content().vector();
        assertNotNull(vector);
        assertEquals(1024, vector.length);
    }
}
