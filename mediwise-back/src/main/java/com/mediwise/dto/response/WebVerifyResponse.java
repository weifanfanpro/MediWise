package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 扫药联网复查响应：搜索结果列表 + 可选结构化建议。
 * <p>由药品 ID 定位档案后发起 DeepSeek 网页搜索；若 AI 整理结构化字段失败，仍正常返回搜索结果列表，suggestion 为 null。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class WebVerifyResponse {
    /** 实际使用的搜索关键词 */
    private String query;

    /** DeepSeek 网页搜索命中列表（按相关性顺序排列，无结果时为空列表而非 null） */
    private List<WebSearchHitVO> results;

    /** 基于前几条搜索摘要由 AI 整理的字段建议，可能为 null（整理失败、超时或返回空内容时） */
    private MedicineSuggestionVO suggestion;
}
