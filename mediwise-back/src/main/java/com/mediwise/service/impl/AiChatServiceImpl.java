package com.mediwise.service.impl;

import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.service.AgentRagChatService;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.dto.request.CheckReminderPlanRequest;
import com.mediwise.dto.response.AiChatResponse;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.Medicine;
import com.mediwise.entity.Reminder;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.MedicineMapper;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.service.AiChatService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.mediwise.common.constant.AppConstants.REDIS_RATE_AI_CHAT;

/**
 * {@inheritDoc}
 * <p>实现：可选知识库 RAG 增强后调用 DeepSeek、会话持久化，并按用户做对话频率限制。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChatServiceImpl implements AiChatService {

    private final AiChatSessionMapper sessionMapper;
    private final MedicineMapper medicineMapper;
    private final ReminderMapper reminderMapper;
    private final RedisUtil redisUtil;
    private final AiProperties aiProperties;
    private final AgentPromptProperties promptProperties;
    private final AgentRagChatService agentRagChatService;

    @Override
    public List<AiChatSession> getSessions(String userId) {
        return sessionMapper.selectList(
                new LambdaQueryWrapper<AiChatSession>()
                        .eq(AiChatSession::getUserId, userId)
                        .orderByDesc(AiChatSession::getUpdatedAt));
    }

    @Override
    public AiChatSession getSessionDetail(String userId, Long sessionId) {
        log.info("getSessionDetail: userId={}, sessionId={}", userId, sessionId);
        AiChatSession session = sessionMapper.selectById(sessionId);
        log.info("getSessionDetail: session={}", session);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BizException("会话不存在");
        }
        return session;
    }

    @Override
    public void deleteSession(String userId, Long sessionId) {
        AiChatSession session = sessionMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BizException("会话不存在");
        }
        sessionMapper.deleteById(sessionId);
    }

    @Override
    public AiChatResponse send(String userId, AiChatSendRequest request) {
        String rateKey = REDIS_RATE_AI_CHAT + userId;
        String count = redisUtil.get(rateKey);
        int dailyRateLimit = Math.max(1, aiProperties.getDailyRateLimit());
        if (count != null && Integer.parseInt(count) >= dailyRateLimit) {
            throw new BizException("请求过于频繁，请稍后再试");
        }

        AiChatSession session;
        if (request.getSessionId() != null) {
            session = sessionMapper.selectById(request.getSessionId());
            if (session == null || !session.getUserId().equals(userId)) {
                throw new BizException("会话不存在");
            }
        } else {
            session = new AiChatSession();
            session.setUserId(userId);
            session.setTitle(request.getMessage().substring(0, Math.min(request.getMessage().length(), 20)));
            session.setMessages("[]");
            session.setCreatedAt(LocalDateTime.now());
            session.setUpdatedAt(LocalDateTime.now());
            sessionMapper.insert(session);
        }

        // 咨询药品：先解析药名，供 RAG 过滤；字段摘要仍作为额外 system 上下文
        String drugNameHint = null;
        Medicine consultMedicine = null;
        if (request.getConsultMedicineId() != null) {
            consultMedicine = medicineMapper.selectById(request.getConsultMedicineId());
            if (consultMedicine != null && StringUtils.hasText(consultMedicine.getName())) {
                drugNameHint = consultMedicine.getName();
            }
        }

        boolean wantRag = !Boolean.FALSE.equals(request.getUseKnowledgeBase());
        AgentRagChatService.AugmentResult rag = wantRag
                ? agentRagChatService.tryAugment(request.getMessage(), drugNameHint)
                : AgentRagChatService.AugmentResult.inactive();

        List<JSONObject> messages = new ArrayList<>();
        // RAG 未启用时用 prompts.chat-system；若未配置则回退 persona
        String fallbackSystem = StringUtils.hasText(promptProperties.getChatSystem())
                ? promptProperties.getChatSystem()
                : promptProperties.getPersona();
        String systemContent = rag.used() ? rag.systemPrompt() : fallbackSystem;
        messages.add(JSONUtil.createObj().set("role", "system").set("content", systemContent));

        if (session.getMessages() != null) {
            JSONArray existing = JSONUtil.parseArray(session.getMessages());
            for (int i = 0; i < existing.size(); i++) {
                messages.add(existing.getJSONObject(i));
            }
        }

        if (consultMedicine != null) {
            String context = String.format("用户正在咨询药品：%s\n适应症：%s\n用量：%s\n禁忌：%s",
                    consultMedicine.getName(), consultMedicine.getIndication(),
                    consultMedicine.getDosageSummary(), consultMedicine.getContraindications());
            messages.add(JSONUtil.createObj().set("role", "system").set("content", context));
        }

        messages.add(JSONUtil.createObj().set("role", "user").set("content", request.getMessage()));

        // OpenAI 兼容 chat.completions
        JSONObject body = JSONUtil.createObj();
        body.set("model", aiProperties.getDeepseekModel());
        body.set("messages", messages);
        body.set("temperature", aiProperties.getChatTemperature());
        body.set("stream", false);

        // enable_search 仅百炼兼容态支持；官方 api.deepseek.com 无此参数
        String baseUrl = aiProperties.getDeepseekBaseUrl();
        if (Boolean.TRUE.equals(request.getWebSearch())
                && baseUrl != null
                && !baseUrl.contains("api.deepseek.com")) {
            body.set("enable_search", true);
        }

        String chatUrl = aiProperties.chatCompletionsUrl();
        String result;
        try {
            result = HttpUtil.createPost(chatUrl)
                    .header("Authorization", "Bearer " + aiProperties.getDeepseekApiKey())
                    .header("Content-Type", "application/json")
                    .body(body.toString())
                    .timeout(Math.max(30_000, aiProperties.getChatTimeoutMs()))
                    .execute()
                    .body();
        } catch (Exception e) {
            log.error("调用DeepSeek API网络异常: {}", e.getMessage(), e);
            throw new BizException("AI服务网络异常，请检查网络后重试");
        }

        JSONObject json = JSONUtil.parseObj(result);

        // 检查 API 是否返回错误
        if (json.containsKey("error")) {
            String errMsg = json.getJSONObject("error").getStr("message");
            log.error("DeepSeek API返回错误: {}", errMsg);
            throw new BizException("AI服务异常：" + (errMsg != null ? errMsg : "未知错误"));
        }

        JSONArray choices = json.getJSONArray("choices");
        if (choices == null || choices.isEmpty()) {
            log.error("DeepSeek API返回空choices，原始响应: {}", result);
            throw new BizException("AI服务返回数据异常，请稍后重试");
        }

        JSONObject choice = choices.getJSONObject(0);
        JSONObject message = choice.getJSONObject("message");
        if (message == null) {
            log.error("DeepSeek API返回空message，原始响应: {}", result);
            throw new BizException("AI服务返回数据异常，请稍后重试");
        }

        String content = message.getStr("content");
        String reasoning = message.getStr("reasoning_content");

        JSONObject assistantMsg = JSONUtil.createObj().set("role", "assistant").set("content", content);
        messages.add(assistantMsg);

        JSONArray msgArray = JSONUtil.createArray();
        for (JSONObject msg : messages) {
            if (!"system".equals(msg.getStr("role"))) {
                msgArray.add(msg);
            }
        }
        session.setMessages(msgArray.toString());
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);

        redisUtil.increment(rateKey);
        if (count == null) {
            redisUtil.expire(rateKey, 1, TimeUnit.MINUTES);
        }

        return AiChatResponse.builder()
                .sessionId(session.getId())
                .title(session.getTitle())
                .content(content)
                .reasoning(reasoning)
                .deepThinking(Boolean.TRUE.equals(request.getDeepThinking()))
                .knowledgeUsed(rag.used())
                .knowledgeHitCount(rag.used() ? rag.hitCount() : null)
                .build();
    }

    @Override
    public AiChatResponse checkReminder(String userId, Long reminderId) {
        Reminder reminder = reminderMapper.selectById(reminderId);
        if (reminder == null) {
            throw new BizException("提醒不存在");
        }

        String prompt = String.format("""
                请评估以下用药提醒计划的合理性，并返回JSON格式的建议。

                药品：%s
                提醒时间：%s
                剂量：%s
                重复模式：%s
                餐时：%s

                请严格按以下JSON格式返回（不要包含其他文字）：
                {
                  "reasonable": true或false,
                  "summary": "一句话总结",
                  "suggestedDailyFrequency": 数字,
                  "suggestedTimes": ["HH:mm", ...],
                  "suggestedDoseText": "建议剂量文本",
                  "suggestedMealTiming": "none/before/after/empty",
                  "notes": "补充说明"
                }
                """,
                reminder.getMedicineName(), reminder.getTime(), reminder.getDoseText(),
                reminder.getRepeatMode(), reminder.getMealTiming());

        AiChatSendRequest request = new AiChatSendRequest();
        request.setMessage(prompt);
        // 结构化 JSON 评估任务不走知识库，避免检索片段干扰输出格式
        request.setUseKnowledgeBase(false);
        AiChatResponse response = send(userId, request);

        AiChatResponse.Suggestion suggestion = parseSuggestion(response.getContent());
        return AiChatResponse.builder()
                .sessionId(response.getSessionId())
                .title(response.getTitle())
                .content(response.getContent())
                .reasoning(response.getReasoning())
                .deepThinking(response.getDeepThinking())
                .suggestion(suggestion)
                .build();
    }

    @Override
    public AiChatResponse checkReminderPlan(String userId, CheckReminderPlanRequest req) {
        CheckReminderPlanRequest.PlanInfo plan = req.getPlan();
        if (plan == null) {
            throw new BizException("计划信息不能为空");
        }

        String timesStr = plan.getTimes() != null ? String.join(", ", plan.getTimes()) : "未设置";

        String prompt = String.format("""
                请评估以下用药提醒计划的合理性。

                【输入信息】
                药品：%s
                用药方式：%s
                每日次数：%s 次
                提醒时间：%s
                用量：%s
                用药与进食关系：%s
                重复规则：%s

                【输出要求】
                1. 先给出详细分析（包括：当前方案是否合理、与常规用法的对比、潜在风险、改进建议等），用通俗易懂的语言，分点阐述
                2. 分析结束后，另起一行输出一个JSON块，格式如下：
                ```json
                {"reasonable": true或false, "summary": "一句话总结", "suggestedDailyFrequency": 数字, "suggestedTimes": ["HH:mm", ...], "suggestedDoseText": "建议剂量文本", "suggestedMealTiming": "none/before/after/empty", "notes": "补充说明"}
                ```
                """,
                plan.getDrugName() != null ? plan.getDrugName() : "未命名药品",
                plan.getUsageMethodLabel() != null ? plan.getUsageMethodLabel() : "其他",
                plan.getDailyFrequency() != null ? plan.getDailyFrequency() : "1",
                timesStr,
                plan.getDoseText() != null ? plan.getDoseText() : "未设置",
                plan.getMealTimingLabel() != null ? plan.getMealTimingLabel() : "未指定",
                plan.getRepeatWeekdaysText() != null ? plan.getRepeatWeekdaysText() : "每天");

        AiChatSendRequest sendReq = new AiChatSendRequest();
        sendReq.setMessage(prompt);
        sendReq.setDeepThinking(Boolean.TRUE.equals(req.getEnableThinking()));
        sendReq.setWebSearch(Boolean.TRUE.equals(req.getEnableSearch()));
        sendReq.setUseKnowledgeBase(false);
        AiChatResponse response = send(userId, sendReq);

        AiChatResponse.Suggestion suggestion = parseSuggestion(response.getContent());
        return AiChatResponse.builder()
                .sessionId(response.getSessionId())
                .title(response.getTitle())
                .content(response.getContent())
                .reasoning(response.getReasoning())
                .deepThinking(response.getDeepThinking())
                .suggestion(suggestion)
                .build();
    }

    private AiChatResponse.Suggestion parseSuggestion(String content) {
        try {
            Pattern pattern = Pattern.compile("\\{[\\s\\S]*\"reasonable\"[\\s\\S]*\\}");
            Matcher matcher = pattern.matcher(content);
            if (matcher.find()) {
                JSONObject json = JSONUtil.parseObj(matcher.group());
                AiChatResponse.Suggestion.SuggestionBuilder builder = AiChatResponse.Suggestion.builder()
                        .reasonable(json.getBool("reasonable"))
                        .summary(json.getStr("summary"))
                        .suggestedDailyFrequency(json.getInt("suggestedDailyFrequency"))
                        .suggestedDoseText(json.getStr("suggestedDoseText"))
                        .suggestedMealTiming(json.getStr("suggestedMealTiming"))
                        .notes(json.getStr("notes"));
                JSONArray times = json.getJSONArray("suggestedTimes");
                if (times != null) {
                    List<String> timeList = new ArrayList<>();
                    for (int i = 0; i < times.size(); i++) {
                        timeList.add(times.getStr(i));
                    }
                    builder.suggestedTimes(timeList);
                }
                return builder.build();
            }
        } catch (Exception e) {
            log.warn("解析AI建议JSON失败: {}", e.getMessage());
        }
        return null;
    }
}
