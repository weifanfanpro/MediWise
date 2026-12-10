package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 扫药联网复查：搜索结果列表 + 可选结构化建议。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class WebVerifyResponse {
    /** 实际搜索词 */
    private String query;
    /** DeepSeek 搜索命中 */
    private List<WebSearchHitVO> results;
    /** 基于搜索摘要整理的字段建议，可能为 null */
    private MedicineSuggestionVO suggestion;
}
