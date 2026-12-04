package com.example.aixiaogou.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import com.example.aixiaogou.entity.ProductEntity;
import com.example.aixiaogou.service.ProductService;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import com.example.aixiaogou.event.ProductCatalogChangedEvent;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.example.aixiaogou.observability.ObservabilityMetrics;

/**
 * 商品知识库检索器（RAG）。
 *
 * 原理：把商品信息构造为"知识片段"，查询时先把问题向量化，
 * 再与每个知识片段做余弦相似度比较，返回最相关的 top3 片段作为回答依据。
 */
public class ProductRetriever implements ContentRetriever {

    private static final Logger log = LoggerFactory.getLogger(ProductRetriever.class);

    private final EmbeddingModel embeddingModel;
    private final ProductService productService;
    private final MongoTemplate mongoTemplate;
    private final ObservabilityMetrics metrics;
    private final double noAnswerThreshold;
    private final String embeddingModelName;
    private final String embeddingConfigVersion;
    private final String productTextVersion;
    private final int expectedDimension;
    private final String collectionName;
    private final ResilienceSupport embeddingResilience = new ResilienceSupport(true);

    /** 知识片段：每件商品一段文本 */
    private volatile List<TextSegment> knowledgeChunks;
    private volatile List<Embedding> chunkEmbeddings;
    private volatile List<Long> indexedProductIds;
    private volatile List<String> indexedAnchorTexts;
    private volatile boolean dirty = true;
    private volatile boolean persistentRetryRequired;

    public ProductRetriever(EmbeddingModel embeddingModel, ProductService productService) {
        this(embeddingModel, productService, null);
    }

    public ProductRetriever(EmbeddingModel embeddingModel, ProductService productService,
                            MongoTemplate mongoTemplate) {
        this(embeddingModel, productService, mongoTemplate, null);
    }

    public ProductRetriever(EmbeddingModel embeddingModel, ProductService productService,
                            MongoTemplate mongoTemplate, ObservabilityMetrics metrics) {
        this(embeddingModel, productService, mongoTemplate, metrics, 0.0);
    }

    public ProductRetriever(EmbeddingModel embeddingModel, ProductService productService,
                            MongoTemplate mongoTemplate, ObservabilityMetrics metrics,
                            double noAnswerThreshold) {
        this(embeddingModel, productService, mongoTemplate, metrics, noAnswerThreshold,
                "unspecified", "v1", "product-text-v2", 0, "product_embeddings");
    }

    public ProductRetriever(EmbeddingModel embeddingModel, ProductService productService,
                            MongoTemplate mongoTemplate, ObservabilityMetrics metrics,
                            double noAnswerThreshold, String embeddingModelName,
                            String embeddingConfigVersion, String productTextVersion,
                            int expectedDimension, String collectionName) {
        this.embeddingModel = embeddingModel;
        this.productService = productService;
        this.mongoTemplate = mongoTemplate;
        this.metrics = metrics;
        this.noAnswerThreshold = noAnswerThreshold;
        this.embeddingModelName = normalized(embeddingModelName, "unspecified");
        this.embeddingConfigVersion = normalized(embeddingConfigVersion, "v1");
        this.productTextVersion = normalized(productTextVersion, "product-text-v2");
        this.expectedDimension = Math.max(0, expectedDimension);
        this.collectionName = normalized(collectionName, "product_embeddings");
    }

    private void ensureKnowledge() {
        if (dirty || persistentRetryRequired || knowledgeChunks == null || chunkEmbeddings == null) {
            synchronized (this) {
                if (dirty || persistentRetryRequired || knowledgeChunks == null || chunkEmbeddings == null) {
                    List<ProductEntity> products = productService.listAvailableProducts();
                    if (mongoTemplate != null) {
                        try {
                            rebuildFromMongo(products);
                            persistentRetryRequired = false;
                        } catch (RuntimeException ex) {
                            if (metrics != null) metrics.rag(true);
                            log.warn("Persistent RAG store unavailable; falling back to in-memory index", ex);
                            rebuildInMemory(products);
                            persistentRetryRequired = true;
                        }
                    } else {
                        rebuildInMemory(products);
                    }
                    dirty = false;
                }
            }
        }
    }

    private void rebuildInMemory(List<ProductEntity> products) {
        List<TextSegment> chunks = products.stream().map(p -> TextSegment.from(productText(p))).toList();
        List<Long> ids = products.stream().map(ProductEntity::getId).toList();
        List<String> anchors = products.stream()
                .map(p -> (p.getName() == null ? "" : p.getName()) + " "
                        + (p.getCategory() == null ? "" : p.getCategory()) + " "
                        + (p.getDescription() == null ? "" : p.getDescription()))
                .toList();
        List<Embedding> embeddings = chunks.isEmpty() ? List.of()
                : embeddingResilience.execute(() -> embeddingModel.embedAll(chunks).content());
        validateEmbeddingSet(chunks, embeddings);
        publishSnapshot(chunks, embeddings, ids, anchors);
    }

    /** MongoDB 持久化 EmbeddingStore：只为新增或文本发生变化的商品重新 embedding。 */
    private void rebuildFromMongo(List<ProductEntity> products) {
        List<TextSegment> chunks = new ArrayList<>();
        List<Embedding> embeddings = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        for (ProductEntity product : products) {
            ids.add(product.getId());
            String text = productText(product);
            String contentHash = sha256(text);
            Document stored = mongoTemplate.findById(product.getId(), Document.class, collectionName);
            List<?> vector = stored == null ? null : stored.getList("embedding", Object.class);
            if (!reusable(stored, vector, contentHash)) {
                float[] fresh = embeddingResilience.execute(() -> embeddingModel.embed(text).content()).vector();
                validateDimension(fresh.length);
                Document doc = new Document("_id", product.getId())
                        .append("productId", product.getId())
                        .append("content", text)
                        .append("contentHash", contentHash)
                        .append("embeddingModel", embeddingModelName)
                        .append("embeddingConfigVersion", embeddingConfigVersion)
                        .append("productTextVersion", productTextVersion)
                        .append("vectorDimension", fresh.length)
                        .append("updatedAt", Instant.now().toString())
                        .append("metadata", new Document("name", product.getName())
                                .append("category", product.getCategory())
                                .append("price", product.getPrice().toPlainString())
                                .append("stock", product.getStock())
                                .append("active", product.getActive()))
                        .append("embedding", toDoubles(fresh));
                mongoTemplate.save(doc, collectionName);
                vector = doc.getList("embedding", Object.class);
            }
            chunks.add(TextSegment.from(text));
            float[] values = toFloats(vector);
            validateDimension(values.length);
            embeddings.add(Embedding.from(values));
        }
        org.springframework.data.mongodb.core.query.Query stale = ids.isEmpty()
                ? org.springframework.data.mongodb.core.query.Query.query(Criteria.where("productId").exists(true))
                : org.springframework.data.mongodb.core.query.Query.query(Criteria.where("productId").nin(ids));
        mongoTemplate.remove(stale, collectionName);
        List<String> anchors = products.stream()
                .map(p -> (p.getName() == null ? "" : p.getName()) + " "
                        + (p.getCategory() == null ? "" : p.getCategory()) + " "
                        + (p.getDescription() == null ? "" : p.getDescription()))
                .toList();
        publishSnapshot(chunks, embeddings, ids, anchors);
    }

    private String productText(ProductEntity p) {
        return String.format("商品ID %d；名称：%s；分类：%s；价格：%.2f 元；库存：%d 件；特点：%s",
                p.getId(), p.getName(), p.getCategory(), p.getPrice(), p.getStock(),
                p.getDescription() == null ? "无" : p.getDescription());
    }

    private List<Double> toDoubles(float[] vector) {
        List<Double> result = new ArrayList<>(vector.length);
        for (float value : vector) result.add((double) value);
        return result;
    }

    private float[] toFloats(List<?> values) {
        float[] result = new float[values.size()];
        for (int i = 0; i < values.size(); i++) result[i] = ((Number) values.get(i)).floatValue();
        return result;
    }

    /** 商品目录变化后只标记失效，下一次查询时再重建索引。 */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public synchronized void markDirty(ProductCatalogChangedEvent event) {
        dirty = true;
    }

    /** 供单元测试和非 Spring 商品导入任务主动失效索引。 */
    public synchronized void markDirty() {
        dirty = true;
    }

    @Override
    public List<Content> retrieve(Query query) {
        ensureKnowledge();
        if (metrics != null) metrics.rag(false);
        // 1. 查询文本向量化
        float[] queryVector = embeddingResilience.execute(() -> embeddingModel.embed(query.text()).content()).vector();

        List<ScoredProduct> scores = score(query.text(), queryVector);

        if (!scores.isEmpty() && noAnswerThreshold > 0
                && (!hasLexicalAnchor(query.text()) || scores.get(0).score() < noAnswerThreshold)) {
            return List.of();
        }

        // 3. 按混合相似度降序取 top3
        scores.sort(Comparator.comparingDouble(ScoredProduct::score).reversed());
        List<Content> results = new ArrayList<>();
        for (int k = 0; k < Math.min(3, scores.size()); k++) {
            if (scores.get(k).score() <= 0) break;
            results.add(Content.from(knowledgeChunks.get(scores.get(k).index()).text()));
        }
        return results;
    }

    /** 仅供默认关闭的内部评估出口使用，不返回商品描述或用户数据。 */
    public RagEvaluationResult evaluate(String queryText) {
        long start = System.nanoTime();
        ensureKnowledge();
        float[] queryVector = embeddingResilience.execute(() -> embeddingModel.embed(queryText).content().vector());
        List<ScoredProduct> ranked = score(queryText, queryVector);
        boolean noAnswer = ranked.isEmpty() || noAnswerThreshold > 0
                && (!hasLexicalAnchor(queryText) || ranked.get(0).score() < noAnswerThreshold);
        List<RagEvaluationResult.RetrievedProduct> results = noAnswer ? List.of() : ranked.stream()
                .limit(3)
                .map(item -> new RagEvaluationResult.RetrievedProduct(item.productId(), item.index() + 1,
                        item.score(), "hybrid-cosine-lexical"))
                .toList();
        return new RagEvaluationResult(queryText, results, noAnswer,
                (System.nanoTime() - start) / 1_000_000);
    }

    private List<ScoredProduct> score(String queryText, float[] queryVector) {
        List<ScoredProduct> scores = new ArrayList<>();
        for (int i = 0; i < knowledgeChunks.size(); i++) {
            double cosine = cosineSimilarity(queryVector, chunkEmbeddings.get(i).vector());
            double lexical = lexicalOverlap(queryText, knowledgeChunks.get(i).text());
            // Hybrid score：保留向量语义召回，同时给商品名/分类/描述中的明确词命中轻量加权。
            double score = cosine * 0.8 + lexical * 0.2;
            scores.add(new ScoredProduct(i, indexedProductIds.get(i), score));
        }
        scores.sort(Comparator.comparingDouble(ScoredProduct::score).reversed());
        return scores;
    }

    private double cosineSimilarity(float[] vecA, float[] vecB) {
        if (vecA == null || vecB == null || vecA.length == 0 || vecA.length != vecB.length) return 0.0;
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < vecA.length; i++) {
            dot += vecA[i] * vecB[i];
            normA += vecA[i] * vecA[i];
            normB += vecB[i] * vecB[i];
        }
        if (normA == 0.0 || normB == 0.0) {
            return 0.0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private double lexicalOverlap(String query, String text) {
        if (query == null || text == null || query.isBlank() || text.isBlank()) return 0.0;
        String q = query.toLowerCase(Locale.ROOT);
        String t = text.toLowerCase(Locale.ROOT);
        int total = 0;
        int matched = 0;
        for (int i = 0; i < q.length(); i++) {
            char current = q.charAt(i);
            if (Character.isWhitespace(current)) continue;
            int end = Math.min(q.length(), i + 2);
            String gram = q.substring(i, end);
            if (gram.length() < 2 && !Character.isLetterOrDigit(current)) continue;
            total++;
            if (t.contains(gram)) matched++;
        }
        return total == 0 ? 0.0 : (double) matched / total;
    }

    private boolean hasLexicalAnchor(String query) {
        if (query == null || query.length() < 2) return false;
        String normalizedQuery = query.toLowerCase(Locale.ROOT);
        if (normalizedQuery.contains("库存")) return true;
        for (int i = 0; i < normalizedQuery.length() - 1; i++) {
            if (Character.isWhitespace(normalizedQuery.charAt(i))) continue;
            String gram = normalizedQuery.substring(i, i + 2);
            for (String anchor : indexedAnchorTexts) {
                if (anchor.toLowerCase(Locale.ROOT).contains(gram)) return true;
            }
        }
        return false;
    }

    private boolean reusable(Document stored, List<?> vector, String contentHash) {
        if (stored == null || vector == null || vector.isEmpty()) return false;
        Number dimension = stored.get("vectorDimension", Number.class);
        return contentHash.equals(stored.getString("contentHash"))
                && embeddingModelName.equals(stored.getString("embeddingModel"))
                && embeddingConfigVersion.equals(stored.getString("embeddingConfigVersion"))
                && productTextVersion.equals(stored.getString("productTextVersion"))
                && dimension != null && dimension.intValue() == vector.size()
                && (expectedDimension == 0 || expectedDimension == vector.size());
    }

    private void validateEmbeddingSet(List<TextSegment> chunks, List<Embedding> embeddings) {
        if (embeddings == null || embeddings.size() != chunks.size()) {
            throw new IllegalStateException("Embedding 返回数量与商品数量不一致");
        }
        Integer dimension = null;
        for (Embedding embedding : embeddings) {
            if (embedding == null || embedding.vector() == null) throw new IllegalStateException("Embedding 结果为空");
            validateDimension(embedding.vector().length);
            if (dimension == null) dimension = embedding.vector().length;
            else if (dimension != embedding.vector().length) throw new IllegalStateException("Embedding 向量维度不一致");
        }
    }

    private void validateDimension(int actual) {
        if (actual <= 0 || expectedDimension > 0 && actual != expectedDimension) {
            throw new IllegalStateException("Embedding 向量维度不符合配置：" + actual);
        }
    }

    private void publishSnapshot(List<TextSegment> chunks, List<Embedding> embeddings,
                                 List<Long> ids, List<String> anchors) {
        // 四个不可变列表全部构建完成后再发布，查询线程不会看到半成品索引。
        knowledgeChunks = List.copyOf(chunks);
        chunkEmbeddings = List.copyOf(embeddings);
        indexedProductIds = List.copyOf(ids);
        indexedAnchorTexts = List.copyOf(anchors);
    }

    private String sha256(String value) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("JVM 缺少 SHA-256", impossible);
        }
    }

    private static String normalized(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private record ScoredProduct(int index, Long productId, double score) { }
}
