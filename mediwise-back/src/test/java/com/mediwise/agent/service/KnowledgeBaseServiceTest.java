package com.mediwise.agent.service;

import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.config.AgentProperties;
import com.mediwise.agent.dto.KnowledgeIngestRequest;
import com.mediwise.common.exception.BizException;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/**
 * 非结构化知识入库分块与元数据单元测试。
 *
 * @author mediwise
 * @date 2026/12/29
 */
class KnowledgeBaseServiceTest {

    private AgentProperties agentProperties;
    private EmbeddingStore<TextSegment> store;
    private EmbeddingModel embeddingModel;
    private KnowledgeBaseService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        agentProperties = new AgentProperties();
        agentProperties.setEnabled(true);
        agentProperties.getRag().setEnabled(true);
        agentProperties.getRag().setChunkTokenSize(120);
        agentProperties.getRag().setChunkOverlapTokens(20);

        store = mock(EmbeddingStore.class);
        embeddingModel = mock(EmbeddingModel.class);
        ObjectProvider<EmbeddingStore<TextSegment>> storeProvider = mock(ObjectProvider.class);
        ObjectProvider<EmbeddingModel> modelProvider = mock(ObjectProvider.class);
        when(storeProvider.getIfAvailable()).thenReturn(store);
        when(modelProvider.getIfAvailable()).thenReturn(embeddingModel);
        when(embeddingModel.embedAll(anyList())).thenAnswer(inv -> {
            List<TextSegment> batch = inv.getArgument(0);
            List<Embedding> embeddings = batch.stream().map(s -> new Embedding(new float[4])).toList();
            return Response.from(embeddings);
        });

        service = new KnowledgeBaseService(agentProperties, new AgentPromptProperties(),
                mock(QdrantProbeService.class), storeProvider, modelProvider);
    }

    @Test
    void ingestText_splits_long_content_with_metadata_and_no_status_sync() {
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            content.append("第").append(i + 1).append("节：")
                    .append("规律作息与均衡饮食是维持健康的基础，出现持续不适请及时就医评估。".repeat(3))
                    .append("\n\n");
        }
        KnowledgeIngestRequest req = new KnowledgeIngestRequest();
        req.setTitle("感冒居家护理指南");
        req.setKbType("health_guide");
        req.setSource("健康科普专栏");
        req.setContent(content.toString());

        Map<String, Object> result = service.ingestText(req);

        int chunkCount = (Integer) result.get("chunkCount");
        assertTrue(chunkCount > 1, "长文本应切分为多个分块");

        ArgumentCaptor<List<TextSegment>> segCaptor = ArgumentCaptor.forClass(List.class);
        verify(store).addAll(anyList(), segCaptor.capture());
        List<TextSegment> captured = segCaptor.getValue();
        assertEquals(chunkCount, captured.size());
        for (int i = 0; i < captured.size(); i++) {
            TextSegment seg = captured.get(i);
            assertEquals("感冒居家护理指南", seg.metadata().getString("title"));
            assertEquals("health_guide", seg.metadata().getString("kb_type"));
            assertEquals("健康科普专栏", seg.metadata().getString("source"));
            assertNotNull(seg.metadata().getString("doc_id"));
            assertEquals(i, seg.metadata().getInteger("chunk_index"));
            assertFalse(seg.text().isBlank());
        }
    }

    @Test
    void ingestText_rejects_missing_title_or_content() {
        KnowledgeIngestRequest noTitle = new KnowledgeIngestRequest();
        noTitle.setContent("正文内容");
        assertThrows(BizException.class, () -> service.ingestText(noTitle));

        KnowledgeIngestRequest noContent = new KnowledgeIngestRequest();
        noContent.setTitle("标题");
        assertThrows(BizException.class, () -> service.ingestText(noContent));
    }
}
