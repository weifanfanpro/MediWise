package com.mediwise.service;

import java.util.List;
import java.util.Map;

/**
 * 根据经纬度查询周边药店（对接地图服务并做结果缓存）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface PharmacyService {
    List<Map<String, Object>> nearby(double lat, double lng, int radius);
}
