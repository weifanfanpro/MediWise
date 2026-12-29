package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

/**
 * DeepSeek 网页搜索单条结果（供 App 展示参考）。
 * <p>字段由 DeepSeek {@code POST /v1/tools/search} 返回项直接映射，搜索源未返回的可选字段为 null。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class WebSearchHitVO {
    /** 重排序相关性得分（浮点数，分数越高相关性越强；搜索接口未返回时为 null） */
    private Double rerankScore;

    /** 网页标题 */
    private String title;

    /** 网页链接（HTTP/HTTPS URL） */
    private String url;

    /** 搜索结果摘要片段（短文本） */
    private String snippet;

    /** 网页正文摘要（整理药品建议时优先于 snippet 使用；搜索源未提供时为 null） */
    private String summary;

    /** 来源站点名称 */
    private String siteName;

    /** 来源站点图标 URL */
    private String siteIcon;

    /** 网页发布或更新日期文本（格式由搜索源返回）；未返回时为 null */
    private String date;

    /** 来源站点权威度等级（DeepSeek 返回的整数等级值，数值含义以搜索接口定义为准）；未返回时为 null */
    private Integer authority;
}
