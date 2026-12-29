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

    /** 智能体与 RAG 分块参数配置 */
    private AgentProperties agentProperties;
    /** 向量库 Mock，捕获写入的分块及元数据 */
    private EmbeddingStore<TextSegment> store;
    /** 向量嵌入模型 Mock，为每批分块返回固定维度向量 */
    private EmbeddingModel embeddingModel;
    /** 被测知识库入库服务实例 */
    private KnowledgeBaseService service;

    /**
     * 初始化开启 RAG 的配置（分块大小 120、重叠 20 token）及向量模型、向量库 Mock 行为。
     */
    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        // 配置 RAG 开启及较小的分块阈值，便于触发长文本切分
        agentProperties = new AgentProperties();
        agentProperties.setEnabled(true);
        agentProperties.getRag().setEnabled(true);
        agentProperties.getRag().setChunkTokenSize(120);
        agentProperties.getRag().setChunkOverlapTokens(20);

        // Mock 向量库与嵌入模型，按输入批次生成等量的 4 维向量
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

    /**
     * 验证长文本入库时按配置切分为多个非空分块，写入数量与返回摘要一致，且每个分块携带完整业务元数据。
     */
    @Test
    void ingestText_splits_long_content_with_metadata_and_no_status_sync() {
        // 构造包含 6 个段落、总长度超过分块阈值的护理指南文本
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

        // 校验返回的分块数大于 1，且与实际写入向量库的分块列表长度一致
        int chunkCount = (Integer) result.get("chunkCount");
        assertTrue(chunkCount > 1, "长文本应切分为多个分块");

        // 捕获写入向量库的分块，逐一校验标题、类型、来源、文档 ID 及连续块序号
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

    /**
     * 验证标题缺失或正文缺失时入库请求被拒绝并抛出业务异常 BizException。
     *
     * @throws BizException 被测方法在标题或正文为空时抛出，由断言捕获校验
     */
    @Test
    void ingestText_rejects_missing_title_or_content() {
        // 缺少标题时抛出 BizException
        KnowledgeIngestRequest noTitle = new KnowledgeIngestRequest();
        noTitle.setContent("正文内容");
        assertThrows(BizException.class, () -> service.ingestText(noTitle));

        // 缺少正文时抛出 BizException
        KnowledgeIngestRequest noContent = new KnowledgeIngestRequest();
        noContent.setTitle("标题");
        assertThrows(BizException.class, () -> service.ingestText(noContent));
    }
}
