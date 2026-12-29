package com.mediwise.agent.config;

import com.mediwise.agent.embedding.FixedDimensionEmbeddingModel;
import com.mediwise.agent.vectorstore.MediWiseQdrantEmbeddingStore;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import io.qdrant.client.grpc.Collections.Distance;
import io.qdrant.client.grpc.Collections.VectorParams;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * RAG 运行时 Bean（LangChain4j）：仅在 {@code mediwise.agent.rag.enabled=true} 时装配，
 * 避免未配 Embedding Key 或 Qdrant 离线时拖垮整个应用启动。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Configuration
@ConditionalOnProperty(prefix = "mediwise.agent.rag", name = "enabled", havingValue = "true")
public class IniRagConfiguration {

    /** 与历史向量数据一致的正文 payload 键名，保持不变以兼容存量向量数据。 */
    private static final String PAYLOAD_TEXT_KEY = "doc_content";

    /**
     * 创建 Qdrant gRPC 客户端 Bean，容器关闭时自动调用 {@link QdrantClient#close()} 释放连接。
     *
     * @param agentProperties Agent 连接配置（读取 host、grpcPort、useTls、apiKey）
     * @return Qdrant gRPC 客户端实例
     */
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

    /**
     * 创建 OpenAI 兼容协议的 EmbeddingModel，并包装为固定维度模型供 Qdrant 建库使用。
     * <p>注意：硅基流动 BAAI/bge-m3 不支持请求体 dimensions 参数，此处刻意不设置该参数。</p>
     *
     * @param agentProperties Agent 配置（读取 embedding 的 apiKey、baseUrl、model、dimensions）
     * @return 固定维度的 EmbeddingModel 实例
     * @throws IllegalStateException RAG 已启用但未配置 embedding.api-key 或 embedding.base-url 时抛出，阻止带病启动
     */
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
        // 硅基 BAAI/bge-m3 不支持请求体 dimensions（会 400 code=20015），切勿调用 builder.dimensions；
        // Qdrant 建库维度由 FixedDimensionEmbeddingModel.dimension() 固定提供。
        OpenAiEmbeddingModel raw = OpenAiEmbeddingModel.builder()
                .baseUrl(normalizeBaseUrl(emb.getBaseUrl()))
                .apiKey(emb.getApiKey())
                .modelName(emb.getModel())
                .build();
        log.info("依尼 RAG：Embedding provider={}, model={}, qdrantDims={}",
                emb.getProvider(), emb.getModel(), emb.getDimensions());
        return new FixedDimensionEmbeddingModel(raw, emb.getDimensions());
    }

    /**
     * 创建面向健康知识的向量存储 Bean，按需先检查并初始化 Qdrant collection。
     * <p>destroyMethod 置空：底层 QdrantClient 由 {@link #iniQdrantClient} 统一管理生命周期，避免重复关闭。</p>
     *
     * @param iniQdrantClient     Qdrant gRPC 客户端
     * @param iniEmbeddingModel   固定维度 EmbeddingModel（提供 collection 向量维度）
     * @param agentProperties     Agent 配置（读取 collectionName 与 initializeSchema）
     * @return 兼容历史 payload 的向量存储实例
     */
    @Bean(destroyMethod = "")
    public EmbeddingStore<TextSegment> iniMedicineEmbeddingStore(QdrantClient iniQdrantClient,
                                                                 EmbeddingModel iniEmbeddingModel,
                                                                 AgentProperties agentProperties) {
        AgentProperties.Rag rag = agentProperties.getRag();
        String collection = rag.getCollectionName();
        if (rag.isInitializeSchema()) {
            ensureCollection(iniQdrantClient, collection, iniEmbeddingModel.dimension());
        }
        return new MediWiseQdrantEmbeddingStore(iniQdrantClient, collection, PAYLOAD_TEXT_KEY);
    }

    /**
     * 检查指定 collection 是否存在，不存在则按 cosine 距离与指定维度创建。
     * <p>初始化失败仅记录 warn 日志、不向上抛出，避免 Qdrant 暂时离线导致整个应用启动失败。</p>
     *
     * @param client      Qdrant gRPC 客户端
     * @param collection  collection 名称
     * @param dimension   向量维度
     */
    private void ensureCollection(QdrantClient client, String collection, int dimension) {
        try {
            Boolean exists = client.collectionExistsAsync(collection).get();
            if (!Boolean.TRUE.equals(exists)) {
                client.createCollectionAsync(collection, VectorParams.newBuilder()
                        .setSize(dimension)
                        .setDistance(Distance.Cosine)
                        .build()).get();
                log.info("依尼 RAG：已创建 Qdrant collection={}，维度={}，距离=Cosine", collection, dimension);
            }
        } catch (Exception e) {
            log.warn("Qdrant collection 初始化检查失败（{}）: {}", collection, e.getMessage());
        }
    }

    /**
     * 规范化 OpenAI 兼容服务根地址：去除末尾斜杠并补齐 {@code /v1} 后缀
     * （LangChain4j 会在 baseUrl 后直接拼接 /embeddings）。
     *
     * @param raw 配置的原始 baseUrl
     * @return 去除尾部斜杠且以 /v1 结尾的根地址
     */
    private static String normalizeBaseUrl(String raw) {
        String base = raw.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base.endsWith("/v1") ? base : base + "/v1";
    }
}
