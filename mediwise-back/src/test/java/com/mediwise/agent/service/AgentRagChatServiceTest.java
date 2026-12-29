package com.mediwise.agent.service;

import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.config.AgentProperties;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 非结构化向量检索白名单过滤单元测试。
 *
 * @author mediwise
 * @date 2026/12/29
 */
class AgentRagChatServiceTest {

    /**
     * 验证开启 RAG 时向量检索正常返回命中片段，且检索请求携带 kb_type 白名单过滤条件。
     */
    @Test
    @SuppressWarnings("unchecked")
    void retrieve_applies_kb_type_whitelist_filter() {
        // 开启智能体与 RAG 开关，准备返回固定向量的模型与向量库 Mock
        AgentProperties props = new AgentProperties();
        props.setEnabled(true);
        props.getRag().setEnabled(true);

        EmbeddingStore<TextSegment> store = mock(EmbeddingStore.class);
        EmbeddingModel model = mock(EmbeddingModel.class);
        ObjectProvider<EmbeddingStore<TextSegment>> storeProvider = mock(ObjectProvider.class);
        ObjectProvider<EmbeddingModel> modelProvider = mock(ObjectProvider.class);
        when(storeProvider.getIfAvailable()).thenReturn(store);
        when(modelProvider.getIfAvailable()).thenReturn(model);
        when(model.embed(any(String.class))).thenReturn(Response.from(new Embedding(new float[4])));
        when(store.search(any(EmbeddingSearchRequest.class))).thenReturn(
                new EmbeddingSearchResult<>(List.of(new EmbeddingMatch<>(0.8, "id-1", null, TextSegment.from("片段")))));

        AgentRagChatService service = new AgentRagChatService(props, new AgentPromptProperties(), storeProvider, modelProvider);
        List<EmbeddingMatch<TextSegment>> hits = service.retrieve("失眠怎么调理");

        // 断言返回命中结果，并通过参数捕获器校验下发给向量库的过滤条件非空
        assertEquals(1, hits.size());
        ArgumentCaptor<EmbeddingSearchRequest> captor = ArgumentCaptor.forClass(EmbeddingSearchRequest.class);
        verify(store).search(captor.capture());
        assertNotNull(captor.getValue().filter(), "检索应携带 kb_type 白名单过滤条件");
    }

    /**
     * 验证 RAG 开关关闭时 retrieve 直接返回空列表，且不调用向量检索。
     */
    @Test
    @SuppressWarnings("unchecked")
    void retrieve_skips_store_when_rag_disabled() {
        // 仅关闭 RAG 子开关，保持智能体总开关开启，隔离验证 RAG 降级分支
        AgentProperties props = new AgentProperties();
        props.setEnabled(true);
        props.getRag().setEnabled(false);
        EmbeddingStore<TextSegment> store = mock(EmbeddingStore.class);
        ObjectProvider<EmbeddingStore<TextSegment>> storeProvider = mock(ObjectProvider.class);
        ObjectProvider<EmbeddingModel> modelProvider = mock(ObjectProvider.class);

        AgentRagChatService service = new AgentRagChatService(props, new AgentPromptProperties(), storeProvider, modelProvider);
        // 断言结果为空且向量库零交互
        assertTrue(service.retrieve("失眠怎么调理").isEmpty());
        verifyNoInteractions(store);
    }
}
