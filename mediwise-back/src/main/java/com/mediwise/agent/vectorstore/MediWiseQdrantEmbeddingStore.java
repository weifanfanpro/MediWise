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

    /** Qdrant gRPC 客户端，用于直接执行检索请求。 */
    private final QdrantClient client;

    /** Qdrant collection 名称。 */
    private final String collectionName;

    /** 正文在 Qdrant payload 中对应的键名（固定为 doc_content）。 */
    private final String payloadTextKey;

    /**
     * 构造兼容历史 payload 的 Qdrant 向量存储。
     *
     * @param client         Qdrant gRPC 客户端
     * @param collectionName Qdrant collection 名称
     * @param payloadTextKey 正文所在的 payload 键名
     */
    public MediWiseQdrantEmbeddingStore(QdrantClient client, String collectionName, String payloadTextKey) {
        super(client, collectionName, payloadTextKey);
        this.client = client;
        this.collectionName = collectionName;
        this.payloadTextKey = payloadTextKey;
    }

    /**
     * {@inheritDoc}
     * <p>实现：直接调用 Qdrant gRPC searchAsync，不返回向量本身；score 使用服务端原生 cosine 相似度，
     * 不再做 {@code (cos+1)/2} 归一化，minScore 直接作为服务端 score_threshold。返回 payload 时布尔值转字符串、
     * 空值与非白名单类型跳过，正文为空白的片段直接丢弃。</p>
     *
     * @throws RuntimeException 检索被中断或 Qdrant gRPC 调用异常时抛出（中断时会恢复当前线程中断标记）
     */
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
            // 恢复中断状态，避免吞掉上层取消/关闭信号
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
            // Qdrant 点 ID 兼容 UUID 字符串与整数两种形式
            String id = point.getId().hasUuid()
                    ? point.getId().getUuid()
                    : String.valueOf(point.getId().getNum());
            matches.add(new EmbeddingMatch<>(Double.valueOf(point.getScore()), id, null,
                    TextSegment.from(text, metadata)));
        }
        return new EmbeddingSearchResult<>(matches);
    }

    /**
     * 将 Qdrant payload 转换为符合 LangChain4j Metadata 类型约束的 Metadata。
     * 布尔值与嵌套 struct/list 转为字符串，忽略空值、空白键及正文键，避免 LC4J Metadata 构造报错。
     *
     * @param payload Qdrant 点原始 payload
     * @param textKey 正文所在的 payload 键名（该键内容已放入 TextSegment 正文，不再重复放入 metadata）
     * @return 符合类型约束的 Metadata 实例
     */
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

    /**
     * 将 LangChain4j Filter 递归转换为 Qdrant Filter：Or 映射为 should、And 映射为 must，
     * 其余叶子条件放入 must。
     *
     * @param filter LangChain4j 元数据过滤条件
     * @return Qdrant gRPC 过滤条件
     * @throws IllegalArgumentException 叶子节点为不支持的过滤类型时抛出
     */
    static io.qdrant.client.grpc.Points.Filter toQdrantFilter(Filter filter) {
        if (filter instanceof Or or) {
            // OR 逻辑映射为 Qdrant should 子句
            return io.qdrant.client.grpc.Points.Filter.newBuilder()
                    .addShould(ConditionFactory.filter(toQdrantFilter(or.left())))
                    .addShould(ConditionFactory.filter(toQdrantFilter(or.right())))
                    .build();
        }
        if (filter instanceof And and) {
            // AND 逻辑映射为 Qdrant must 子句
            return io.qdrant.client.grpc.Points.Filter.newBuilder()
                    .addMust(ConditionFactory.filter(toQdrantFilter(and.left())))
                    .addMust(ConditionFactory.filter(toQdrantFilter(and.right())))
                    .build();
        }
        return io.qdrant.client.grpc.Points.Filter.newBuilder()
                .addMust(toLeafCondition(filter))
                .build();
    }

    /**
     * 将叶子过滤条件转换为 Qdrant Condition。
     * 当前实现中 IsEqualTo 与 IsNotEqualTo 均映射为 matchKeyword 条件，比较值统一转为字符串。
     *
     * @param filter 叶子过滤条件
     * @return Qdrant 过滤 Condition
     * @throws IllegalArgumentException 非 IsEqualTo / IsNotEqualTo 类型时抛出
     */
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
