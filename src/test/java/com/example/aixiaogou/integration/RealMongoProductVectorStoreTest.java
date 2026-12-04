package com.example.aixiaogou.integration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;
import com.example.aixiaogou.ai.ProductRetriever;
import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.service.ProductService;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.rag.query.Query;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.mongodb.core.MongoTemplate;

@EnabledIfEnvironmentVariable(named = "P001_REAL_MONGO_VECTOR_TEST", matches = "true")
class RealMongoProductVectorStoreTest {
    private static final String COLLECTION = "product_embeddings_quality_20261203_test";

    @Test
    void realMongoPersistsUpdatesAndRemovesProductVectors() {
        String uri = System.getenv().getOrDefault("MONGODB_URI", "mongodb://localhost:27017/ai_xiaogou");
        try (MongoClient client = MongoClients.create(uri)) {
            MongoTemplate mongo = new MongoTemplate(client, databaseName(uri));
            mongo.dropCollection(COLLECTION);
            try {
                ProductService products = mock(ProductService.class);
                EmbeddingModel model = mock(EmbeddingModel.class);
                ProductEntity first = product("真实向量耳机", "299.00");
                ProductEntity updated = product("真实向量耳机", "279.00");
                when(products.listAvailableProducts()).thenReturn(List.of(first), List.of(updated), List.of());
                when(model.embed(anyString())).thenAnswer(invocation -> Response.from(
                        Embedding.from(vector(invocation.getArgument(0, String.class)))));
                ProductRetriever retriever = new ProductRetriever(model, products, mongo, null, 0,
                        "deterministic-test-model", "cfg-real-mongo-1", "text-2", 3, COLLECTION);

                assertFalse(retriever.retrieve(Query.from("耳机")).isEmpty());
                Document initial = mongo.findById(90002L, Document.class, COLLECTION);
                assertNotNull(initial);
                assertEquals("299.00", ((Document) initial.get("metadata")).getString("price"));
                assertEquals(3, initial.getInteger("vectorDimension"));

                retriever.markDirty();
                retriever.retrieve(Query.from("耳机"));
                Document changed = mongo.findById(90002L, Document.class, COLLECTION);
                assertEquals("279.00", ((Document) changed.get("metadata")).getString("price"));

                retriever.markDirty();
                assertTrue(retriever.retrieve(Query.from("耳机")).isEmpty());
                assertEquals(0, mongo.getCollection(COLLECTION).countDocuments());
            } finally {
                mongo.dropCollection(COLLECTION);
            }
        }
    }

    private ProductEntity product(String name, String price) {
        ProductEntity p = new ProductEntity();
        p.setId(90002L); p.setName(name); p.setCategory("耳机"); p.setPrice(new BigDecimal(price));
        p.setStock(8); p.setDescription("学生 轻便 降噪"); p.setActive(true);
        return p;
    }

    private float[] vector(String text) {
        int hash = text.hashCode();
        return new float[]{1f, Math.abs(hash % 100) / 100f, 0.5f};
    }

    private String databaseName(String uri) {
        String withoutQuery = uri.contains("?") ? uri.substring(0, uri.indexOf('?')) : uri;
        int slash = withoutQuery.lastIndexOf('/');
        return slash >= 0 && slash < withoutQuery.length() - 1 ? withoutQuery.substring(slash + 1) : "ai_xiaogou";
    }
}
