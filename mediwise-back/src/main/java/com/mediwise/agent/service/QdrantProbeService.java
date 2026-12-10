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

    private final AgentProperties agentProperties;

    public ProbeResult probe() {
        AgentProperties.Qdrant q = agentProperties.getQdrant();
        String base = String.format("%s://%s:%d",
                q.isUseTls() ? "https" : "http", q.getHost(), q.getHttpPort());
        try {
            HttpRequest rootReq = HttpRequest.get(base + "/")
                    .timeout(5_000);
            applyApiKey(rootReq, q.getApiKey());
            HttpResponse rootResp = rootReq.execute();
            if (!rootResp.isOk()) {
                return ProbeResult.fail("根路径探测失败 HTTP " + rootResp.getStatus());
            }
            JSONObject root = JSONUtil.parseObj(rootResp.body());
            String version = root.getStr("version");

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

    private static void applyApiKey(HttpRequest request, String apiKey) {
        if (StringUtils.hasText(apiKey)) {
            request.header("api-key", apiKey);
        }
    }

    public record ProbeResult(boolean reachable, String version, String message, List<String> collections) {
        static ProbeResult ok(String version, List<String> collections) {
            return new ProbeResult(true, version, "ok", collections);
        }

        static ProbeResult fail(String message) {
            return new ProbeResult(false, null, message, List.of());
        }
    }
}
