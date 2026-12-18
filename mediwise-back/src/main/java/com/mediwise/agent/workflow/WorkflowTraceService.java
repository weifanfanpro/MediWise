package com.mediwise.agent.workflow;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.mapper.AiMessageFeedbackMapper;
import com.mediwise.agent.workflow.AiMessageFeedback;
import com.mediwise.mapper.AiWorkflowTraceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工作流埋点：写入事件并汇总运营指标（意图分布、候选确认率、工具成功率、路由耗时）。
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowTraceService {

    private final AiWorkflowTraceMapper traceMapper;
    private final AiMessageFeedbackMapper feedbackMapper;

    public void intent(String userId, Long sessionId, String intent, boolean handled, long durationMs, String drugName) {
        AiWorkflowTrace t = base(userId, sessionId, intent, "INTENT",
                handled ? "HANDLED" : "PASS", drugName);
        t.setDurationMs(durationMs);
        save(t);
    }

    public void event(String userId, Long sessionId, String intent, String eventType, String value, String detail) {
        save(base(userId, sessionId, intent, eventType, value, detail));
    }

    /** 大模型调用指标：模型、耗时、token、成功失败。 */
    public void llm(String userId, Long sessionId, String model, long durationMs, long totalTokens,
                    boolean success, String error) {
        JSONObject detail = JSONUtil.createObj()
                .set("durationMs", durationMs)
                .set("totalTokens", totalTokens)
                .set("success", success)
                .set("error", error == null ? "" : error);
        event(userId, sessionId, "LLM", "LLM_CALL", model, detail.toString());
    }

    /** 工具调用结果：eventValue = 工具名, detail = OK / FAIL:message */
    public void tool(String userId, Long sessionId, String intent, String toolName, boolean success, String detail) {
        event(userId, sessionId, intent, "TOOL_CALL", toolName,
                (success ? "OK" : "FAIL") + (detail == null ? "" : ":" + detail));
    }

    private AiWorkflowTrace base(String userId, Long sessionId, String intent, String type, String value, String detail) {
        AiWorkflowTrace t = new AiWorkflowTrace();
        t.setUserId(userId);
        t.setSessionId(sessionId);
        t.setIntent(intent);
        t.setEventType(type);
        t.setEventValue(value);
        t.setDetail(detail);
        t.setCreatedAt(LocalDateTime.now());
        return t;
    }

    /** 埋点写入失败不影响主流程。 */
    private void save(AiWorkflowTrace trace) {
        try {
            traceMapper.insert(trace);
        } catch (Exception e) {
            log.debug("工作流埋点写入失败（忽略）: {}", e.getMessage());
        }
    }

    /** 汇总最近 days 天指标。 */
    public Map<String, Object> metrics(int days) {
        int safeDays = Math.min(90, Math.max(1, days));
        LocalDateTime since = LocalDateTime.now().minusDays(safeDays);
        List<AiWorkflowTrace> rows;
        try {
            rows = traceMapper.selectList(
                    new LambdaQueryWrapper<AiWorkflowTrace>().ge(AiWorkflowTrace::getCreatedAt, since));
        } catch (Exception e) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("days", safeDays);
            empty.put("error", "埋点表不可用，请先执行 sql/init_ai_workflow_traces.sql");
            return empty;
        }

        Map<String, Long> intentCounts = new LinkedHashMap<>();
        Map<String, Long> eventCounts = new LinkedHashMap<>();
        Map<String, long[]> intentDuration = new HashMap<>();
        long candidateConfirmYes = 0;
        long candidateConfirmNo = 0;
        long toolOk = 0;
        long toolFail = 0;
        double confidenceSum = 0;
        long confidenceCount = 0;
        long llmCalls = 0;
        long llmSuccess = 0;
        long llmFail = 0;
        long llmDurationSum = 0;
        long llmTokens = 0;

        for (AiWorkflowTrace t : rows) {
            if ("INTENT".equals(t.getEventType())) {
                intentCounts.merge(t.getIntent() == null ? "UNKNOWN" : t.getIntent(), 1L, Long::sum);
                long[] agg = intentDuration.computeIfAbsent(t.getIntent() == null ? "UNKNOWN" : t.getIntent(),
                        k -> new long[2]);
                agg[0] += t.getDurationMs() == null ? 0 : t.getDurationMs();
                agg[1]++;
            } else {
                eventCounts.merge(t.getEventType(), 1L, Long::sum);
            }
            if ("DRUG_CONFIRM".equals(t.getEventType())) {
                if ("CONFIRMED".equals(t.getEventValue())) {
                    candidateConfirmYes++;
                } else if ("NO_MATCH".equals(t.getEventValue())) {
                    candidateConfirmNo++;
                }
            }
            if ("TOOL_CALL".equals(t.getEventType())) {
                if (t.getDetail() != null && t.getDetail().startsWith("OK")) {
                    toolOk++;
                } else {
                    toolFail++;
                }
            }
            if ("ROUTER_CONFIDENCE".equals(t.getEventType())) {
                try {
                    confidenceSum += Double.parseDouble(t.getEventValue());
                    confidenceCount++;
                } catch (Exception ignore) {
                }
            }
            if ("LLM_CALL".equals(t.getEventType())) {
                llmCalls++;
                try {
                    JSONObject d = JSONUtil.parseObj(t.getDetail());
                    if (d.getBool("success", false)) {
                        llmSuccess++;
                    } else {
                        llmFail++;
                    }
                    llmDurationSum += d.getLong("durationMs", 0L);
                    llmTokens += d.getLong("totalTokens", 0L);
                } catch (Exception ignore) {
                }
            }
        }

        Map<String, Double> avgDuration = new LinkedHashMap<>();
        intentDuration.forEach((k, v) -> avgDuration.put(k, v[1] == 0 ? 0.0 : Math.round(v[0] * 100.0 / v[1]) / 100.0));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("days", safeDays);
        result.put("totalTraces", rows.size());
        result.put("intentCounts", intentCounts);
        result.put("eventCounts", eventCounts);
        result.put("avgRouteDurationMs", avgDuration);
        result.put("drugConfirmConfirmRate", (candidateConfirmYes + candidateConfirmNo) == 0
                ? null : Math.round(candidateConfirmYes * 1000.0 / (candidateConfirmYes + candidateConfirmNo)) / 10.0);
        result.put("toolSuccessRate", (toolOk + toolFail) == 0
                ? null : Math.round(toolOk * 1000.0 / (toolOk + toolFail)) / 10.0);
        result.put("avgRouterConfidence", confidenceCount == 0
                ? null : Math.round(confidenceSum * 1000.0 / confidenceCount) / 1000.0);
        Map<String, Object> llm = new LinkedHashMap<>();
        llm.put("calls", llmCalls);
        llm.put("success", llmSuccess);
        llm.put("fail", llmFail);
        llm.put("successRate", llmCalls == 0 ? null
                : Math.round(llmSuccess * 1000.0 / llmCalls) / 10.0);
        llm.put("avgDurationMs", llmCalls == 0 ? 0 : Math.round(llmDurationSum * 1.0 / llmCalls));
        llm.put("totalTokens", llmTokens);
        result.put("llm", llm);
        try {
            long up = feedbackMapper.selectCount(new LambdaQueryWrapper<AiMessageFeedback>()
                    .ge(AiMessageFeedback::getCreatedAt, since).eq(AiMessageFeedback::getVote, 1));
            long down = feedbackMapper.selectCount(new LambdaQueryWrapper<AiMessageFeedback>()
                    .ge(AiMessageFeedback::getCreatedAt, since).eq(AiMessageFeedback::getVote, -1));
            Map<String, Object> fb = new LinkedHashMap<>();
            fb.put("up", up);
            fb.put("down", down);
            fb.put("positiveRate", (up + down) == 0 ? null
                    : Math.round(up * 1000.0 / (up + down)) / 10.0);
            result.put("feedback", fb);
        } catch (Exception e) {
            result.put("feedback", Map.of("error", "反馈表不可用"));
        }
        return result;
    }
}
