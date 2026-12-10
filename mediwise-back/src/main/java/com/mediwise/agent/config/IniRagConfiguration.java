package com.mediwise.agent.config;

import com.mediwise.agent.embedding.FixedDimensionEmbeddingModel;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.qdrant.QdrantVectorStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * RAG 运行时 Bean：仅在 {@code mediwise.agent.rag.enabled=true} 时装配，
 * 避免未配 Embedding Key 时拖垮整个应用启动。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Configuration
@ConditionalOnProperty(prefix = "mediwise.agent.rag", name = "enabled", havingValue = "true")
public class IniRagConfiguration {

    @Bean(destroyMethod = "close")
    public QdrantClient iniQdrantClient(AgentProperties agentProperties) {
        AgentProperties.Qdrant q = agentProperties.getQdrant();
        QdrantGrpcClient.Builder grpc = QdrantGrpcClient.newBuilder(
                q.getHost(), q.getGrpcPort(), q.isUseTls());
        if (StringUtils.hasText(q.getApiKey())) {
            grpc.withApiKey(q.getApiKey());
        }
        log.info("依尼 RAG：连接 Qdrant gRPC {}:{}", q.getHost(), q.getGrpcPort());
        return new QdrantClient(grpc.build());
    }

    @Bean
    public EmbeddingModel iniEmbeddingModel(AgentProperties agentProperties) {
        AgentProperties.Embedding emb = agentProperties.getEmbedding();
        if (!StringUtils.hasText(emb.getApiKey())) {
            throw new IllegalStateException(
                    "RAG 已启用但未配置 mediwise.agent.embedding.api-key，请写入 mediwise-agent.yaml / Nacos");
        }
        if (!StringUtils.hasText(emb.getBaseUrl())) {
            throw new IllegalStateException("RAG 已启用但未配置 mediwise.agent.embedding.base-url");
        }
        // 硅基 BAAI/bge-m3 不支持请求体 dimensions（会 400 code=20015）；
        // Qdrant 建库维度改由 FixedDimensionEmbeddingModel 固定返回。
        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(emb.getBaseUrl())
                .apiKey(emb.getApiKey())
                .build();
        OpenAiEmbeddingOptions options = OpenAiEmbeddingOptions.builder()
                .model(emb.getModel())
                .build();
        log.info("依尼 RAG：Embedding provider={}, model={}, qdrantDims={}",
                emb.getProvider(), emb.getModel(), emb.getDimensions());
        EmbeddingModel raw = new OpenAiEmbeddingModel(api, MetadataMode.EMBED, options);
        return new FixedDimensionEmbeddingModel(raw, emb.getDimensions());
    }

    @Bean
    public VectorStore iniMedicineVectorStore(QdrantClient iniQdrantClient,
                                              EmbeddingModel iniEmbeddingModel,
                                              AgentProperties agentProperties) {
        AgentProperties.Rag rag = agentProperties.getRag();
        return QdrantVectorStore.builder(iniQdrantClient, iniEmbeddingModel)
                .collectionName(rag.getCollectionName())
                .initializeSchema(rag.isInitializeSchema())
                .build();
    }

    @Bean
    public TokenTextSplitter iniTokenTextSplitter(AgentProperties agentProperties) {
        AgentProperties.Rag rag = agentProperties.getRag();
        // TokenTextSplitter(defaultChunkSize, minChunkSizeChars, minChunkLengthToEmbed, maxNumChunks, keepSeparator)
        return new TokenTextSplitter(
                rag.getChunkTokenSize(),
                rag.getChunkMinChars(),
                5,
                10_000,
                true);
    }
}
