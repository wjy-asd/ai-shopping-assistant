package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.CompletableFuture;

import com.example.aixiaogou.common.DomainException;
import org.junit.jupiter.api.Test;

class AiChatRequestContextServiceTest {

    @Test
    void contextCanBeResolvedFromAnotherThreadByToolMemoryId() {
        AiChatRequestContextService service = new AiChatRequestContextService();
        var context = service.open(7L, "chat-7", "request-1");

        long userId = CompletableFuture.supplyAsync(
                () -> service.require(context.memoryKey()).userId()).join();

        assertEquals(7L, userId);
        service.close(context);
        assertThrows(DomainException.class, () -> service.require(context.memoryKey()));
    }

    @Test
    void concurrentRequestForSameConversationIsRejected() {
        AiChatRequestContextService service = new AiChatRequestContextService();
        var context = service.open(7L, "chat-7", "request-1");
        assertThrows(DomainException.class, () -> service.open(7L, "chat-7", "request-2"));
        service.close(context);
    }
}
