package com.mediwise.agent.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 管理端知识库文档列表项（按 doc_id 聚合切分段）。
 *
 * @author mediwise
 * @date 2026/12/16
 */
@Data
@Builder
public class KnowledgeDocVO {

    /** 业务文档 ID */
    private String docId;

    /** 展示名（商品名优先） */
    private String displayName;

    /** 商品名称 */
    private String tradeName;

    /** 通用名称 */
    private String genericName;

    /** 批准文号 */
    private String approvalNumber;

    /** 关联药品库主键 */
    private Long libraryId;

    /** 切分段数量 */
    private Integer chunkCount;

    /** 来源 */
    private String source;
}
