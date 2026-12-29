package com.mediwise.agent.vectorstore;

import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.filter.Filter;
import dev.langchain4j.store.embedding.filter.comparison.IsEqualTo;
import dev.langchain4j.store.embedding.filter.comparison.IsNotEqualTo;
import dev.langchain4j.store.embedding.filter.logical.And;
import dev.langchain4j.store.embedding.filter.logical.Or;
import dev.langchain4j.store.embedding.qdrant.QdrantEmbeddingStore;
import io.qdrant.client.ConditionFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.WithPayloadSelectorFactory;
import io.qdrant.client.WithVectorsSelectorFactory;
import io.qdrant.client.grpc.JsonWithInt.Value;
import io.qdrant.client.grpc.Points.Condition;
import io.qdrant.client.grpc.Points.ScoredPoint;
import io.qdrant.client.grpc.Points.SearchPoints;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 兼容历史向量 payload 的 Qdrant {@link TextSegment} 存储：
 * 继承 LangChain4j {@link QdrantEmbeddingStore} 的写入/删除能力，覆写 {@link #search} 检索逻辑。
 * <p>原因：LC4J 1.0.1 的 {@code Metadata} 仅支持字符串/数字/UUID 值，原实现检索时把 Qdrant payload
 * 中的布尔值、null 值原样塞进 {@code Metadata} 会导致异常；且原实现将 score 归一化为 {@code (cos+1)/2}。
 * 本类检索侧将布尔值转字符串、跳过空值，并直接使用 Qdrant 服务端 cosine score 与 score_threshold。</p>
 *
 * @author mediwise
 * @date 2026/12/29
 */
public class MediWiseQdrantEmbeddingStore extends QdrantEmbeddingStore {

    private final QdrantClient client;
    private final String collectionName;
    private final String payloadTextKey;

    public MediWiseQdrantEmbeddingStore(QdrantClient client, String collectionName, String payloadTextKey) {
        super(client, collectionName, payloadTextKey);
        this.client = client;
        this.collectionName = collectionName;
        this.payloadTextKey = payloadTextKey;
    }

    @Override
    public EmbeddingSearchResult<TextSegment> search(EmbeddingSearchRequest request) {
        SearchPoints.Builder builder = SearchPoints.newBuilder()
                .setCollectionName(collectionName)
                .addAllVector(request.queryEmbedding().vectorAsList())
                .setWithVectors(WithVectorsSelectorFactory.enable(false))
                .setWithPayload(WithPayloadSelectorFactory.enable(true))
                .setLimit(request.maxResults())
                .setScoreThreshold((float) request.minScore());
        if (request.filter() != null) {
            builder.setFilter(toQdrantFilter(request.filter()));
        }

        List<ScoredPoint> results;
        try {
            results = client.searchAsync(builder.build()).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        List<EmbeddingMatch<TextSegment>> matches = new ArrayList<>(results.size());
        for (ScoredPoint point : results) {
            Map<String, Value> payload = point.getPayloadMap();
            Value textValue = payload.get(payloadTextKey);
            String text = textValue != null ? textValue.getStringValue() : "";
            if (text.isBlank()) {
                // TextSegment 不允许空白文本；异常空片段直接跳过，不阻断整批检索
                continue;
            }
            Metadata metadata = toSafeMetadata(payload, payloadTextKey);
            String id = point.getId().hasUuid()
                    ? point.getId().getUuid()
                    : String.valueOf(point.getId().getNum());
            matches.add(new EmbeddingMatch<>(Double.valueOf(point.getScore()), id, null,
                    TextSegment.from(text, metadata)));
        }
        return new EmbeddingSearchResult<>(matches);
    }

    /** 将 Qdrant payload 转换为符合 LangChain4j Metadata 类型约束的 Metadata（布尔转字符串，忽略空值）。 */
    static Metadata toSafeMetadata(Map<String, Value> payload, String textKey) {
        Map<String, Object> safe = new HashMap<>();
        for (Map.Entry<String, Value> entry : payload.entrySet()) {
            String key = entry.getKey();
            Value value = entry.getValue();
            if (key == null || key.isBlank() || key.equals(textKey) || value == null) {
                continue;
            }
            Object converted = switch (value.getKindCase()) {
                case STRING_VALUE -> value.getStringValue();
                case INTEGER_VALUE -> value.getIntegerValue();
                case DOUBLE_VALUE -> value.getDoubleValue();
                case BOOL_VALUE -> String.valueOf(value.getBoolValue());
                case STRUCT_VALUE -> value.getStructValue().toString();
                case LIST_VALUE -> value.getListValue().toString();
                default -> null;
            };
            if (converted != null) {
                safe.put(key, converted);
            }
        }
        return new Metadata(safe);
    }

    /** 将 LangChain4j Filter 转换为 Qdrant Filter（支持等值/不等值与 AND/OR 嵌套）。 */
    static io.qdrant.client.grpc.Points.Filter toQdrantFilter(Filter filter) {
        if (filter instanceof Or or) {
            return io.qdrant.client.grpc.Points.Filter.newBuilder()
                    .addShould(ConditionFactory.filter(toQdrantFilter(or.left())))
                    .addShould(ConditionFactory.filter(toQdrantFilter(or.right())))
                    .build();
        }
        if (filter instanceof And and) {
            return io.qdrant.client.grpc.Points.Filter.newBuilder()
                    .addMust(ConditionFactory.filter(toQdrantFilter(and.left())))
                    .addMust(ConditionFactory.filter(toQdrantFilter(and.right())))
                    .build();
        }
        return io.qdrant.client.grpc.Points.Filter.newBuilder()
                .addMust(toLeafCondition(filter))
                .build();
    }

    private static Condition toLeafCondition(Filter filter) {
        if (filter instanceof IsEqualTo eq) {
            return ConditionFactory.matchKeyword(eq.key(), String.valueOf(eq.comparisonValue()));
        }
        if (filter instanceof IsNotEqualTo neq) {
            return ConditionFactory.matchKeyword(neq.key(), String.valueOf(neq.comparisonValue()));
        }
        throw new IllegalArgumentException("Unsupported Qdrant filter type: " + filter.getClass().getName());
    }
}
