package com.mediwise.agent.vectorstore;

import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.store.embedding.filter.Filter;
import io.qdrant.client.ValueFactory;
import io.qdrant.client.grpc.JsonWithInt.Value;
import io.qdrant.client.grpc.Points;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static dev.langchain4j.store.embedding.filter.MetadataFilterBuilder.metadataKey;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Qdrant payload 兼容转换与过滤转换单元测试。
 *
 * @author mediwise
 * @date 2026/12/29
 */
class MediWiseQdrantEmbeddingStoreTest {

    /**
     * 验证 payload 转 Metadata 时剔除正文字段与空值，并将布尔值转为字符串、保留数值类型。
     */
    @Test
    void safeMetadata_handles_bool_null_and_text_key() {
        // 构造包含正文、字符串、布尔、整数及空值的 Qdrant payload
        Map<String, Value> payload = new HashMap<>();
        payload.put("doc_content", ValueFactory.value("正文"));
        payload.put("drug_name", ValueFactory.value("布洛芬片"));
        payload.put("is_quantifiable", ValueFactory.value(true));
        payload.put("daily_frequency", ValueFactory.value(3L));
        payload.put("nullable_field", ValueFactory.nullValue());

        // 以 doc_content 作为正文字段键执行转换
        Metadata metadata = MediWiseQdrantEmbeddingStore.toSafeMetadata(payload, "doc_content");

        // 校验业务字段保留类型转换正确，正文与 null 字段被剔除
        assertEquals("布洛芬片", metadata.getString("drug_name"));
        assertEquals("true", metadata.getString("is_quantifiable"));
        assertEquals(3L, metadata.getLong("daily_frequency"));
        assertFalse(metadata.containsKey("doc_content"));
        assertFalse(metadata.containsKey("nullable_field"));
    }

    /**
     * 验证多条件 OR 过滤表达式转换为 Qdrant should 过滤条件。
     */
    @Test
    void or_filter_converts_to_qdrant_should_filter() {
        // 构造商品名、通用名等多字段匹配同一关键词的 OR 嵌套条件
        Filter filter = metadataKey("drug_name").isEqualTo("布洛芬")
                .or(metadataKey("trade_name").isEqualTo("布洛芬"))
                .or(metadataKey("generic_name").isEqualTo("布洛芬"));

        Points.Filter qdrantFilter = MediWiseQdrantEmbeddingStore.toQdrantFilter(filter);

        // 断言生成非空的 should 分支条件
        assertTrue(qdrantFilter.getShouldCount() > 0);
    }
}
