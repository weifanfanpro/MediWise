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

    @Test
    void safeMetadata_handles_bool_null_and_text_key() {
        Map<String, Value> payload = new HashMap<>();
        payload.put("doc_content", ValueFactory.value("正文"));
        payload.put("drug_name", ValueFactory.value("布洛芬片"));
        payload.put("is_quantifiable", ValueFactory.value(true));
        payload.put("daily_frequency", ValueFactory.value(3L));
        payload.put("nullable_field", ValueFactory.nullValue());

        Metadata metadata = MediWiseQdrantEmbeddingStore.toSafeMetadata(payload, "doc_content");

        assertEquals("布洛芬片", metadata.getString("drug_name"));
        assertEquals("true", metadata.getString("is_quantifiable"));
        assertEquals(3L, metadata.getLong("daily_frequency"));
        assertFalse(metadata.containsKey("doc_content"));
        assertFalse(metadata.containsKey("nullable_field"));
    }

    @Test
    void or_filter_converts_to_qdrant_should_filter() {
        Filter filter = metadataKey("drug_name").isEqualTo("布洛芬")
                .or(metadataKey("trade_name").isEqualTo("布洛芬"))
                .or(metadataKey("generic_name").isEqualTo("布洛芬"));

        Points.Filter qdrantFilter = MediWiseQdrantEmbeddingStore.toQdrantFilter(filter);

        assertTrue(qdrantFilter.getShouldCount() > 0);
    }
}
