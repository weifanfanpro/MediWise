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

    /** 工作流埋点事件 Mapper，对应表 {@code ai_workflow_traces}。 */
    private final AiWorkflowTraceMapper traceMapper;
    /** 用户消息点赞/点踩反馈 Mapper，对应表 {@code ai_message_feedback}。 */
    private final AiMessageFeedbackMapper feedbackMapper;

    /**
     * 记录一次意图路由结果（事件类型 {@code INTENT}）。
     *
     * @param userId     用户 id
     * @param sessionId  会话 id
     * @param intent     路由命中的意图标识
     * @param handled    是否由工作流处理完成：{@code true} 记为 {@code HANDLED}，{@code false} 记为 {@code PASS}（放行到原直聊流程）
     * @param durationMs 路由耗时（毫秒）
     * @param drugName   识别出的药品名或附加详情，写入 {@code detail} 字段，可为 {@code null}
     */
    public void intent(String userId, Long sessionId, String intent, boolean handled, long durationMs, String drugName) {
        AiWorkflowTrace t = base(userId, sessionId, intent, "INTENT",
                handled ? "HANDLED" : "PASS", drugName);
        t.setDurationMs(durationMs);
        save(t);
    }

    /**
     * 记录一条通用工作流事件。
     *
     * @param userId    用户 id
     * @param sessionId 会话 id
     * @param intent    所属板块意图，如 {@code DRUG_CONSULT}、{@code REMINDER_SETUP}
     * @param eventType 事件类型，如 {@code DRUG_CONFIRM}、{@code ROUTER_CONFIDENCE}、{@code REMINDER_PROPOSED}
     * @param value     事件值，含义随 {@code eventType} 而定（如确认结果 {@code CONFIRMED}/{@code NO_MATCH}、置信度数值字符串）
     * @param detail    附加详情（JSON 或普通文本），可为 {@code null}
     */
    public void event(String userId, Long sessionId, String intent, String eventType, String value, String detail) {
        save(base(userId, sessionId, intent, eventType, value, detail));
    }

    /**
     * 大模型调用指标：模型、耗时、token、成功失败。
     * <p>落库时 {@code intent} 固定写为 {@code "LLM"}，{@code eventType} 为 {@code LLM_CALL}，{@code eventValue} 为模型名。</p>
     *
     * @param userId      用户 id
     * @param sessionId   会话 id
     * @param model       调用的模型名
     * @param durationMs  调用耗时（毫秒）
     * @param totalTokens 本次消耗的总 token 数
     * @param success     是否调用成功
     * @param error       失败原因或异常信息，{@code null} 归一化为空串
     */
    public void llm(String userId, Long sessionId, String model, long durationMs, long totalTokens,
                    boolean success, String error) {
        JSONObject detail = JSONUtil.createObj()
                .set("durationMs", durationMs)
                .set("totalTokens", totalTokens)
                .set("success", success)
                .set("error", error == null ? "" : error);
        event(userId, sessionId, "LLM", "LLM_CALL", model, detail.toString());
    }

    /**
     * 工具调用结果：{@code eventValue} = 工具名, {@code detail} = {@code OK[:message]} 或 {@code FAIL[:message]}。
     *
     * @param userId    用户 id
     * @param sessionId 会话 id
     * @param intent    调用工具所属板块意图，如 {@code REMINDER_SETUP}
     * @param toolName  工具名称，写入 {@code eventValue}
     * @param success   是否成功，决定 {@code detail} 前缀为 {@code OK} 或 {@code FAIL}
     * @param detail    成功/失败附加说明，非 {@code null} 时以冒号拼接在前缀后
     */
    public void tool(String userId, Long sessionId, String intent, String toolName, boolean success, String detail) {
        event(userId, sessionId, intent, "TOOL_CALL", toolName,
                (success ? "OK" : "FAIL") + (detail == null ? "" : ":" + detail));
    }

    /**
     * 构建一条带当前服务器时间的埋点实体（尚未设置自增主键与路由耗时）。
     *
     * @param userId    用户 id
     * @param sessionId 会话 id
     * @param intent    意图标识
     * @param type      事件类型
     * @param value     事件值
     * @param detail    详情文本
     * @return 待插入的埋点实体
     */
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

    /**
     * 埋点写入失败不影响主流程：捕获全部异常并降级为 {@code debug} 日志。
     *
     * @param trace 待写入的埋点实体
     */
    private void save(AiWorkflowTrace trace) {
        try {
            traceMapper.insert(trace);
        } catch (Exception e) {
            log.debug("工作流埋点写入失败（忽略）: {}", e.getMessage());
        }
    }

    /**
     * 汇总最近 days 天指标。
     * <p>从数据库查出时间窗口内全部埋点后在内存聚合；比例类指标（百分数 0~100）在无样本时返回 {@code null}。</p>
     *
     * @param days 统计天数，会被收敛到 1~90 天
     * @return 指标 Map，包含 {@code days}、{@code totalTraces}、{@code intentCounts}、{@code eventCounts}、
     *         {@code avgRouteDurationMs}、{@code drugConfirmConfirmRate}、{@code toolSuccessRate}、
     *         {@code avgRouterConfidence}、{@code llm}（含 {@code calls}/{@code success}/{@code fail}/{@code successRate}/{@code avgDurationMs}/{@code totalTokens}）
     *         与 {@code feedback}（含 {@code up}/{@code down}/{@code positiveRate}）；埋点表查询失败时返回仅含 {@code days} 和 {@code error} 的降级 Map
     */
    public Map<String, Object> metrics(int days) {
        int safeDays = Math.min(90, Math.max(1, days));
        LocalDateTime since = LocalDateTime.now().minusDays(safeDays);
        List<AiWorkflowTrace> rows;
        try {
            rows = traceMapper.selectList(
                    new LambdaQueryWrapper<AiWorkflowTrace>().ge(AiWorkflowTrace::getCreatedAt, since));
        } catch (Exception e) {
            // 埋点表未初始化或不可用时不抛错，返回提示执行初始化 SQL 的降级结构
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

        // 遍历窗口内埋点分别累计意图分布、候选确认、工具成败、路由置信度与 LLM 指标
        for (AiWorkflowTrace t : rows) {
            // INTENT 事件单独统计意图次数与耗时（数组 [0]=耗时总和, [1]=样本数），不计入 eventCounts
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
            // detail 以 "OK" 开头即判定工具调用成功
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
                    // 非数值的置信度记录直接跳过，不计入样本分母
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
                    // detail 非合法 JSON 时仍计入调用总次数，仅跳过成功/失败与耗时/token 累加
                }
            }
        }

        Map<String, Double> avgDuration = new LinkedHashMap<>();
        intentDuration.forEach((k, v) -> avgDuration.put(k, v[1] == 0 ? 0.0 : Math.round(v[0] * 100.0 / v[1]) / 100.0));

        // 比例指标统一换算为 0~100 的百分数并保留 1 位小数，无样本时置 null 供前端区分“无数据”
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
            // 反馈表独立统计：vote=1 为赞，vote=-1 为踩；表不可用时仅降级 feedback 子项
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
