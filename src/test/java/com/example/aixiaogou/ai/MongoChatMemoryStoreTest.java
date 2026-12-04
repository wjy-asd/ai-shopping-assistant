package com.example.aixiaogou.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;

@ExtendWith(MockitoExtension.class)
class MongoChatMemoryStoreTest {

    @Mock MongoTemplate mongoTemplate;

    @Test
    void storesTheCompositeUserAndMemoryKey() {
        MongoChatMemoryStore store = new MongoChatMemoryStore(mongoTemplate);
        store.updateMessages("2:chat-001", List.of());

        ArgumentCaptor<MongoChatMemoryStore.MongoMemoryDoc> captor =
                ArgumentCaptor.forClass(MongoChatMemoryStore.MongoMemoryDoc.class);
        verify(mongoTemplate).save(captor.capture(), eq(MongoChatMemoryStore.COLLECTION));
        assertEquals("2:chat-001", captor.getValue().getId());
    }
}
