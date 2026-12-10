package com.mediwise.agent.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 管理端文本入库请求（框架阶段先支持纯文本，后续再接 PDF/批量）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class KnowledgeIngestRequest {

    @NotBlank(message = "content 不能为空")
    private String content;

    /** 药品通用名 / 展示名，写入向量 metadata。 */
    private String drugName;

    /** 章节：适应症 / 用法用量 / 禁忌 等。 */
    private String section;

    /** 来源标识，如 manual / pdf:xxx。 */
    private String source;

    /** 业务侧文档 ID，便于后续按文档覆盖更新。 */
    private String docId;
}
