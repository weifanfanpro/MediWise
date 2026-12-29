package com.mediwise.agent.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 管理端非结构化知识库文档列表项（按 doc_id 聚合分块）。
 *
 * @author mediwise
 * @date 2026/12/16
 */
@Data
@Builder
public class KnowledgeDocVO {

    /** 业务文档 ID */
    private String docId;

    /** 文档标题 */
    private String title;

    /** 知识分类/类型：health_guide / symptom_qa / drug_label_pdf 等 */
    private String kbType;

    /** 来源 */
    private String source;

    /** 分块数量 */
    private Integer chunkCount;
}
