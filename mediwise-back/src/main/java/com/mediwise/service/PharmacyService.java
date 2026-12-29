package com.mediwise.service;

import java.util.List;
import java.util.Map;

/**
 * 周边药店查询服务：根据经纬度对接百度地图 Place 周边检索接口，并用 Redis 缓存检索结果。
 * <p>缓存键由纬度、经度与实际生效半径拼接（前缀 {@code REDIS_PHARMACY_CACHE}），命中缓存时不调用外部接口；缓存时长取配置 {@code mapProperties.cacheMinutes}（至少 1 分钟）。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface PharmacyService {

    /**
     * 查询指定坐标周边的药店列表（按百度 Place 检索返回顺序，仅单页结果，不做分页）。
     * <p>查询前校验已配置百度地图 AK；坐标、半径组合命中 Redis 缓存时直接反序列化返回，否则实时请求百度 Place 接口（要求返回 {@code status=0}），成功后写入 Redis 缓存。</p>
     *
     * @param lat    中心点纬度（百度地图坐标系）
     * @param lng    中心点经度（百度地图坐标系）
     * @param radius 搜索半径（单位：米）；小于等于 0 时使用配置的默认半径 {@code defaultRadiusMeters}
     * @return 药店信息 Map 列表，每项含 {@code name}、{@code address}、{@code phone}、{@code lat}、{@code lng}、{@code distance}（单位：米，可能为 null）；无结果时返回空列表
     * @throws com.mediwise.common.exception.BizException 未配置地图 AK（{@code MAP_SERVICE_UNAVAILABLE}）、百度接口返回非 0 状态码（{@code MAP_SERVICE_ERROR}，如配额或 AK 异常）或网络请求/响应解析异常（{@code NEARBY_PHARMACY_FAILED}）时抛出
     */
    List<Map<String, Object>> nearby(double lat, double lng, int radius);
}
