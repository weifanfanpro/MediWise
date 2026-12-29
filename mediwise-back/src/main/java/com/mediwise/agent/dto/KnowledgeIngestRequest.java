package com.mediwise.agent.dto;

import lombok.Data;

/**
 * 管理端非结构化知识入库请求：面向健康科普、症状问答、用药指南、PDF/文本说明书等长文本。
 * 只写入 Qdrant 向量库，不关联也不修改药品库 {@code medicine_library}。
 *
 * @author mediwise
 * @date 2026/12/29
 */
@Data
public class KnowledgeIngestRequest {

    /** 文档标题（必填） */
    private String title;

    /** 知识分类/类型，如 health_guide / symptom_qa / drug_label_pdf；默认 health_guide */
    private String kbType;

    /** 来源标识（如 manual、指南名称等），默认 manual */
    private String source;

    /** 长文本正文（必填），入库前按段落/行/句递归分块并保留重叠 */
    private String content;

    /** 可选业务文档 ID：传入相同 docId 时先删除旧分块再写入，实现覆盖更新 */
    private String docId;
}
