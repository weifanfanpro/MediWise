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

    @Test
    @SuppressWarnings("unchecked")
    void retrieve_applies_kb_type_whitelist_filter() {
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

        assertEquals(1, hits.size());
        ArgumentCaptor<EmbeddingSearchRequest> captor = ArgumentCaptor.forClass(EmbeddingSearchRequest.class);
        verify(store).search(captor.capture());
        assertNotNull(captor.getValue().filter(), "检索应携带 kb_type 白名单过滤条件");
    }

    @Test
    @SuppressWarnings("unchecked")
    void retrieve_skips_store_when_rag_disabled() {
        AgentProperties props = new AgentProperties();
        props.setEnabled(true);
        props.getRag().setEnabled(false);
        EmbeddingStore<TextSegment> store = mock(EmbeddingStore.class);
        ObjectProvider<EmbeddingStore<TextSegment>> storeProvider = mock(ObjectProvider.class);
        ObjectProvider<EmbeddingModel> modelProvider = mock(ObjectProvider.class);

        AgentRagChatService service = new AgentRagChatService(props, new AgentPromptProperties(), storeProvider, modelProvider);
        assertTrue(service.retrieve("失眠怎么调理").isEmpty());
        verifyNoInteractions(store);
    }
}
