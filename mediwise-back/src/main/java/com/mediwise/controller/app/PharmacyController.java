package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.config.MapProperties;
import com.mediwise.service.PharmacyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * App 附近药店，前缀 {@code /api/app/pharmacy}。
 * <p>{@code POST /api/app/pharmacy/nearby} 在 {@link com.mediwise.config.WebMvcConfig} 中排除 JWT 拦截，为公开接口。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/pharmacy")
@RequiredArgsConstructor
public class PharmacyController {

    /** 附近药店检索服务（百度地图 POI + Redis 缓存） */
    private final PharmacyService pharmacyService;
    /** 地图服务配置（默认搜索半径、百度地图 AK 等） */
    private final MapProperties mapProperties;

    /**
     * 附近药店查询。radius 可选，未传或非正数时使用 {@code mediwise.map.default-radius-meters}。
     * <p>Service 层按经纬度与半径命中 Redis 缓存时直接返回，否则调用百度地图检索并写入缓存。</p>
     *
     * @param lat    查询参数：纬度（十进制度数）
     * @param lng    查询参数：经度（十进制度数）
     * @param radius 可选查询参数：搜索半径，单位米；未传或 ≤0 时使用配置默认值
     * @return 附近药店 POI 信息列表（名称、地址、距离、经纬度等键值对）
     * @throws com.mediwise.common.exception.BizException 地图服务未配置 AK 不可用时抛出
     */
    @PostMapping("/nearby")
    public R<List<Map<String, Object>>> nearby(@RequestParam double lat,
                                                @RequestParam double lng,
                                                @RequestParam(required = false) Integer radius) {
        int r = radius != null && radius > 0
                ? radius
                : mapProperties.getDefaultRadiusMeters();
        return R.ok(pharmacyService.nearby(lat, lng, r));
    }
}
