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
    private String agentName;
    private boolean agentEnabled;
    private boolean ragEnabled;
    private String collectionName;
    private int embeddingDimensions;
    private String embeddingModel;
    private boolean embeddingConfigured;
    private boolean qdrantReachable;
    private String qdrantVersion;
    private String qdrantMessage;
    private List<String> collections;
}
