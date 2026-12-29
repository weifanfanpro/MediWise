package com.mediwise.agent.service;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 用 Qdrant HTTP(6333) 做连通性探测，不依赖 RAG 是否启用 / gRPC Bean 是否装配。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QdrantProbeService {

    /** Qdrant HTTP 地址与鉴权配置。 */
    private final AgentProperties agentProperties;

    /**
     * 探测 Qdrant HTTP 连通性、服务版本与 collection 列表。
     * 任何网络异常或 HTTP 非 200 均捕获转为失败结果，不向调用方抛出异常。
     *
     * @return 探测结果；失败时 {@code reachable=false}、version 为 null、collections 为空列表、message 记录原因
     */
    public ProbeResult probe() {
        AgentProperties.Qdrant q = agentProperties.getQdrant();
        String base = String.format("%s://%s:%d",
                q.isUseTls() ? "https" : "http", q.getHost(), q.getHttpPort());
        try {
            // 先请求根路径确认服务存活并获取版本号（超时 5 秒）
            HttpRequest rootReq = HttpRequest.get(base + "/")
                    .timeout(5_000);
            applyApiKey(rootReq, q.getApiKey());
            HttpResponse rootResp = rootReq.execute();
            if (!rootResp.isOk()) {
                return ProbeResult.fail("根路径探测失败 HTTP " + rootResp.getStatus());
            }
            JSONObject root = JSONUtil.parseObj(rootResp.body());
            String version = root.getStr("version");

            // 再拉取 collection 列表，确认 API 可用及鉴权是否通过
            HttpRequest listReq = HttpRequest.get(base + "/collections")
                    .timeout(5_000);
            applyApiKey(listReq, q.getApiKey());
            HttpResponse listResp = listReq.execute();
            if (!listResp.isOk()) {
                return ProbeResult.fail("collections 探测失败 HTTP " + listResp.getStatus());
            }
            JSONObject listJson = JSONUtil.parseObj(listResp.body());
            JSONArray arr = listJson.getByPath("result.collections", JSONArray.class);
            List<String> names = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.size(); i++) {
                    JSONObject item = arr.getJSONObject(i);
                    if (item != null && item.getStr("name") != null) {
                        names.add(item.getStr("name"));
                    }
                }
            }
            return ProbeResult.ok(version, names);
        } catch (Exception e) {
            log.warn("Qdrant HTTP 探测失败: {}", e.getMessage());
            return ProbeResult.fail(e.getMessage());
        }
    }

    /**
     * 向 HTTP 请求附加 Qdrant api-key 请求头（仅当 apiKey 非空白时）。
     *
     * @param request HTTP 请求对象
     * @param apiKey  Qdrant API Key，可为空
     */
    private static void applyApiKey(HttpRequest request, String apiKey) {
        if (StringUtils.hasText(apiKey)) {
            request.header("api-key", apiKey);
        }
    }

    /**
     * Qdrant 连通性探测结果。
     *
     * @param reachable   Qdrant 是否可达且 collections 接口正常
     * @param version     Qdrant 版本号；不可达时为 null
     * @param message     探测结果说明（成功为 ok，失败为失败原因）
     * @param collections 已存在的 collection 名称列表；失败时为空列表
     * @author mediwise
     * @date 2026/12/29
     */
    public record ProbeResult(boolean reachable, String version, String message, List<String> collections) {

        /**
         * 构造探测成功结果。
         *
         * @param version     Qdrant 版本号
         * @param collections collection 名称列表
         * @return reachable=true 的探测结果
         */
        static ProbeResult ok(String version, List<String> collections) {
            return new ProbeResult(true, version, "ok", collections);
        }

        /**
         * 构造探测失败结果。
         *
         * @param message 失败原因说明
         * @return reachable=false、version=null、collections 为空列表的探测结果
         */
        static ProbeResult fail(String message) {
            return new ProbeResult(false, null, message, List.of());
        }
    }
}
