package com.mediwise.agent.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class KnowledgeSearchRequest {

    @NotBlank(message = "query 不能为空")
    private String query;

    /** 可选：按药名过滤（metadata.drug_name）。 */
    private String drugName;

    private Integer topK;
}
