package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

/**
 * DeepSeek 网页搜索单条结果（供 App 展示参考）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class WebSearchHitVO {
    private Double rerankScore;
    private String title;
    private String url;
    private String snippet;
    private String summary;
    private String siteName;
    private String siteIcon;
    private String date;
    private Integer authority;
}
