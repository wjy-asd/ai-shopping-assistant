package com.example.aixiaogou.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;

import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.service.ProductService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.rag.query.Query;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.bson.Document;
import org.mockito.ArgumentCaptor;

@ExtendWith(MockitoExtension.class)
class ProductRetrieverTest {

    @Mock EmbeddingModel embeddingModel;
    @Mock ProductService productService;
    @Mock MongoTemplate mongoTemplate;

    @Test
    void buildsOnceThenRebuildsAfterCatalogInvalidation() {
        when(productService.listAvailableProducts()).thenReturn(List.of(product("跑鞋")));
        when(embeddingModel.embedAll(any())).thenReturn(Response.from(List.of(Embedding.from(new float[]{1, 0}))));
        when(embeddingModel.embed(any(String.class))).thenReturn(Response.from(Embedding.from(new float[]{1, 0})));
        ProductRetriever retriever = new ProductRetriever(embeddingModel, productService);

        assertFalse(retriever.retrieve(Query.from("跑鞋")).isEmpty());
        retriever.retrieve(Query.from("跑鞋"));
        verify(embeddingModel, times(1)).embedAll(any());

        retriever.markDirty();
        retriever.retrieve(Query.from("跑鞋"));
        verify(embeddingModel, times(2)).embedAll(any());
        verify(productService, times(2)).listAvailableProducts();
    }

    @Test
    void persistentStoreSavesEmbeddingAndReusesIndex() {
        when(productService.listAvailableProducts()).thenReturn(List.of(product("跑鞋")));
        when(mongoTemplate.findById(any(), eq(Document.class), eq("product_embeddings"))).thenReturn(null);
        when(embeddingModel.embed(any(String.class))).thenReturn(Response.from(Embedding.from(new float[]{1, 0})));
        ProductRetriever retriever = new ProductRetriever(embeddingModel, productService, mongoTemplate);

        assertFalse(retriever.retrieve(Query.from("跑鞋")).isEmpty());
        retriever.retrieve(Query.from("跑鞋"));
        verify(mongoTemplate, times(1)).save(any(Document.class), eq("product_embeddings"));
        verify(productService, times(1)).listAvailableProducts();
        verify(embeddingModel, times(3)).embed(any(String.class));
    }

    @Test
    void persistentStoreFailureFallsBackToMemoryIndex() {
        when(productService.listAvailableProducts()).thenReturn(List.of(product("跑鞋")));
        when(mongoTemplate.findById(any(), eq(Document.class), eq("product_embeddings")))
                .thenThrow(new IllegalStateException("mongo unavailable"));
        when(embeddingModel.embedAll(any())).thenReturn(Response.from(List.of(Embedding.from(new float[]{1, 0}))));
        when(embeddingModel.embed(any(String.class))).thenReturn(Response.from(Embedding.from(new float[]{1, 0})));
        ProductRetriever retriever = new ProductRetriever(embeddingModel, productService, mongoTemplate);
        assertFalse(retriever.retrieve(Query.from("跑鞋")).isEmpty());
        verify(embeddingModel).embedAll(any());
    }

    @Test
    void hybridScoreKeepsLexicalProductMatchAndSupportsNoAnswer() {
        when(productService.listAvailableProducts()).thenReturn(List.of(product("跑鞋")));
        when(embeddingModel.embedAll(any())).thenReturn(Response.from(List.of(Embedding.from(new float[]{1, 0}))));
        when(embeddingModel.embed(any(String.class))).thenAnswer(invocation -> {
            String query = invocation.getArgument(0);
            return Response.from(Embedding.from(query.contains("跑鞋") ? new float[]{1, 0} : new float[]{0, 1}));
        });
        ProductRetriever retriever = new ProductRetriever(embeddingModel, productService, null, null, 0.25);

        assertFalse(retriever.retrieve(Query.from("跑鞋怎么样")).isEmpty());
        assertTrue(retriever.retrieve(Query.from("今天天气怎么样")).isEmpty());
    }

    @Test
    void noAnswerRequiresNoLexicalProductAnchorEvenWhenVectorScoreIsHigh() {
        when(productService.listAvailableProducts()).thenReturn(List.of(product("跑鞋")));
        when(embeddingModel.embedAll(any())).thenReturn(Response.from(List.of(Embedding.from(new float[]{1, 0}))));
        when(embeddingModel.embed(any(String.class))).thenReturn(Response.from(Embedding.from(new float[]{1, 0})));
        ProductRetriever retriever = new ProductRetriever(embeddingModel, productService, null, null, 0.25);

        assertTrue(retriever.retrieve(Query.from("智能手表")).isEmpty());
    }

    @Test
    void embeddingMetadataContainsVersionDimensionAndContentHash() {
        when(productService.listAvailableProducts()).thenReturn(List.of(product("办公显示器")));
        when(mongoTemplate.findById(any(), eq(Document.class), eq("quality_vectors"))).thenReturn(null);
        when(embeddingModel.embed(any(String.class))).thenReturn(Response.from(Embedding.from(new float[]{1, 0, 0})));
        ProductRetriever retriever = new ProductRetriever(embeddingModel, productService, mongoTemplate, null,
                0, "text-embedding-v3", "cfg-2", "text-3", 3, "quality_vectors");
        retriever.retrieve(Query.from("办公显示器"));

        ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
        verify(mongoTemplate).save(captor.capture(), eq("quality_vectors"));
        Document saved = captor.getValue();
        assertEquals("text-embedding-v3", saved.getString("embeddingModel"));
        assertEquals("cfg-2", saved.getString("embeddingConfigVersion"));
        assertEquals("text-3", saved.getString("productTextVersion"));
        assertEquals(3, saved.getInteger("vectorDimension"));
        assertFalse(saved.getString("contentHash").isBlank());
    }

    @Test
    void persistentFailureIsRetriedOnNextRetrieval() {
        ProductEntity product = product("跑鞋");
        String content = "商品ID 1；名称：跑鞋；分类：运动鞋；价格：399.00 元；库存：10 件；特点：测试商品";
        Document reusable = new Document("_id", 1L).append("productId", 1L).append("content", content)
                .append("contentHash", sha256(content)).append("embeddingModel", "unspecified")
                .append("embeddingConfigVersion", "v1").append("productTextVersion", "product-text-v2")
                .append("vectorDimension", 2).append("embedding", List.of(1.0, 0.0));
        when(productService.listAvailableProducts()).thenReturn(List.of(product));
        when(mongoTemplate.findById(any(), eq(Document.class), eq("product_embeddings")))
                .thenThrow(new IllegalStateException("down")).thenReturn(reusable);
        when(embeddingModel.embedAll(any())).thenReturn(Response.from(List.of(Embedding.from(new float[]{1, 0}))));
        when(embeddingModel.embed(any(String.class))).thenReturn(Response.from(Embedding.from(new float[]{1, 0})));
        ProductRetriever retriever = new ProductRetriever(embeddingModel, productService, mongoTemplate);

        retriever.retrieve(Query.from("跑鞋"));
        retriever.retrieve(Query.from("跑鞋"));
        verify(mongoTemplate, times(2)).findById(any(), eq(Document.class), eq("product_embeddings"));
    }

    private String sha256(String value) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    private ProductEntity product(String name) {
        ProductEntity product = new ProductEntity();
        product.setId(1L);
        product.setName(name);
        product.setCategory("运动鞋");
        product.setPrice(BigDecimal.valueOf(399));
        product.setStock(10);
        product.setDescription("测试商品");
        product.setActive(true);
        return product;
    }
}
