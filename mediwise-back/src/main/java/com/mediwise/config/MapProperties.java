package com.mediwise.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 百度地图 Place API 等可调参数。
 * <p>配置前缀 {@code mediwise.map}，只从 Nacos {@code mediwise.yaml} 读取，
 * 避免 AK、检索词、半径、缓存等写死在代码或本地 application.yml。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Data
@ConfigurationProperties(prefix = "mediwise.map")
public class MapProperties {

    /** 百度地图开放平台 AK（Place API）。 */
    private String baiduAk = "";

    /**
     * Place 周边检索完整 URL 模板。
     * 占位符：{@code {query}} {@code {lat}} {@code {lng}} {@code {radius}} {@code {scope}} {@code {ak}}
     */
    private String placeSearchUrl =
            "https://api.map.baidu.com/place/v2/search"
                    + "?query={query}&location={lat},{lng}&radius={radius}"
                    + "&scope={scope}&output=json&ak={ak}";

    /** 周边检索关键词，默认「药店」。 */
    private String placeQuery = "药店";

    /**
     * scope=2 返回 detail_info（含 distance）；scope=1 仅基础字段。
     */
    private int placeScope = 2;

    /** 未传 radius 时的默认搜索半径（米）。 */
    private int defaultRadiusMeters = 3000;

    /** 附近药店结果 Redis 缓存分钟数。 */
    private int cacheMinutes = 15;
}
