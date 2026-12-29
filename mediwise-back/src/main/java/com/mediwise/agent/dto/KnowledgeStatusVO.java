package com.mediwise.agent.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 依尼知识库 / RAG 运行状态（管理端探测与展示）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class KnowledgeStatusVO {
    /** Agent 机器人对外名称。 */
    private String agentName;

    /** Agent 模块总开关是否开启。 */
    private boolean agentEnabled;

    /** RAG 向量检索开关是否开启（不代表向量库 Bean 一定装配成功）。 */
    private boolean ragEnabled;

    /** 配置的 Qdrant collection 名称。 */
    private String collectionName;

    /** Embedding 向量维度（建 Qdrant collection 使用的固定维度）。 */
    private int embeddingDimensions;

    /** Embedding 模型名称。 */
    private String embeddingModel;

    /** Embedding API Key 与 baseUrl 是否均已配置。 */
    private boolean embeddingConfigured;

    /** Qdrant HTTP 服务是否连通（不依赖 RAG 是否启用）。 */
    private boolean qdrantReachable;

    /** Qdrant 服务版本号；探测失败时为 null。 */
    private String qdrantVersion;

    /** Qdrant 探测结果说明（连通为 ok，失败为具体原因）。 */
    private String qdrantMessage;

    /** Qdrant 当前已有的 collection 名称列表；探测失败时为空列表。 */
    private List<String> collections;
}
