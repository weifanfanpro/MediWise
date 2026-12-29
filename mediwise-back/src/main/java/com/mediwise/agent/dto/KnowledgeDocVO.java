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

    /** 业务文档 ID；历史无 doc_id 的点聚合为 {@code legacy:药名|文号|pointId} 形式。 */
    private String docId;

    /** 文档标题；历史数据缺失时回退 drug_name / trade_name，仍为空则回退 docId。 */
    private String title;

    /** 知识分类/类型：health_guide / symptom_qa / drug_label_pdf 等；历史数据可能为 null。 */
    private String kbType;

    /** 来源标识（如 manual、指南名称等）；历史数据可能为 null。 */
    private String source;

    /** 该文档聚合到的向量分块数量。 */
    private Integer chunkCount;
}
