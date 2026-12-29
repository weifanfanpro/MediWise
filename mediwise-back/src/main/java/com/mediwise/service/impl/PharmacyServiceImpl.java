package com.mediwise.service.impl;

import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.MapProperties;
import com.mediwise.service.PharmacyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.mediwise.common.constant.AppConstants.REDIS_PHARMACY_CACHE;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 周边药店查询服务实现。
 * <p>实现：调用百度地图 Place 周边检索接口查询药店，结果以经纬度与搜索半径为键缓存至 Redis。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PharmacyServiceImpl implements PharmacyService {

    /** Redis 工具，用于缓存周边药店检索结果。 */
    private final RedisUtil redisUtil;
    /** 地图服务配置（百度 AK、检索地址模板、默认半径、检索范围与缓存时长）。 */
    private final MapProperties mapProperties;

    /**
     * 查询指定坐标周边的药店列表。
     *
     * @param lat    纬度
     * @param lng    经度
     * @param radius 搜索半径（米），小于等于 0 时使用配置的默认半径
     * @return 药店信息列表，每项包含 name、address、phone、lat、lng、distance（单位：米，可能为 null）
     * @throws BizException 未配置地图 AK（{@code MAP_SERVICE_UNAVAILABLE}）、百度接口返回非 0 状态（{@code MAP_SERVICE_ERROR}）或网络/解析异常（{@code NEARBY_PHARMACY_FAILED}）时抛出
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<Map<String, Object>> nearby(double lat, double lng, int radius) {
        if (!StringUtils.hasText(mapProperties.getBaiduAk())) {
            log.error("未配置百度地图 AK（mediwise.map.baidu-ak）");
            throw new BizException(MAP_SERVICE_UNAVAILABLE);
        }

        int searchRadius = radius > 0 ? radius : mapProperties.getDefaultRadiusMeters();
        String cacheKey = REDIS_PHARMACY_CACHE + lat + ":" + lng + ":" + searchRadius;
        String cached = redisUtil.get(cacheKey);
        if (cached != null) {
            // 命中缓存直接反序列化返回，避免重复调用外部地图接口
            return JSONUtil.toList(cached, Map.class).stream()
                    .map(m -> (Map<String, Object>) m)
                    .toList();
        }

        try {
            String query = URLEncoder.encode(
                    mapProperties.getPlaceQuery(), StandardCharsets.UTF_8);
            String url = mapProperties.getPlaceSearchUrl()
                    .replace("{query}", query)
                    .replace("{lat}", String.valueOf(lat))
                    .replace("{lng}", String.valueOf(lng))
                    .replace("{radius}", String.valueOf(searchRadius))
                    .replace("{scope}", String.valueOf(mapProperties.getPlaceScope()))
                    .replace("{ak}", mapProperties.getBaiduAk());

            log.debug("百度 Place 周边检索: lat={}, lng={}, radius={}", lat, lng, searchRadius);
            String result = HttpUtil.get(url);
            JSONObject json = JSONUtil.parseObj(result);

            // 百度 Place 接口约定 status=0 为成功，其余状态码表示配额、AK 或参数异常
            if (json.getInt("status") != 0) {
                log.warn("百度地图返回异常 status={}, message={}",
                        json.getInt("status"), json.getStr("message"));
                throw new BizException(MAP_SERVICE_ERROR);
            }

            List<Map<String, Object>> pharmacies = new ArrayList<>();
            JSONArray results = json.getJSONArray("results");
            if (results != null) {
                for (int i = 0; i < results.size(); i++) {
                    JSONObject item = results.getJSONObject(i);
                    Map<String, Object> pharmacy = new HashMap<>();
                    pharmacy.put("name", item.getStr("name"));
                    pharmacy.put("address", item.getStr("address"));
                    pharmacy.put("phone", item.getStr("telephone"));
                    JSONObject location = item.getJSONObject("location");
                    if (location != null) {
                        pharmacy.put("lat", location.getDouble("lat"));
                        pharmacy.put("lng", location.getDouble("lng"));
                    }
                    JSONObject detail = item.getJSONObject("detail_info");
                    pharmacy.put("distance", detail != null ? detail.getInt("distance") : null);
                    pharmacies.add(pharmacy);
                }
            }

            int cacheMinutes = Math.max(1, mapProperties.getCacheMinutes());
            redisUtil.set(cacheKey, JSONUtil.toJsonStr(pharmacies), cacheMinutes, TimeUnit.MINUTES);
            return pharmacies;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("查询附近药店失败", e);
            throw new BizException(NEARBY_PHARMACY_FAILED);
        }
    }
}
