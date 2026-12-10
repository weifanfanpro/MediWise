package com.mediwise.service;

import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.dto.request.CheckReminderPlanRequest;
import com.mediwise.dto.response.AiChatResponse;
import com.mediwise.entity.AiChatSession;

import java.util.List;

/**
 * App AI 用药顾问：会话管理与对话、提醒合理性校验。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AiChatService {

    /**
     * 当前用户的会话列表。
     *
     * @param userId 当前用户
     * @return 会话列表
     */
    List<AiChatSession> getSessions(String userId);

    /**
     * 会话详情（含历史消息）。
     *
     * @param userId    当前用户
     * @param sessionId 会话 id
     * @return 会话实体
     */
    AiChatSession getSessionDetail(String userId, Long sessionId);

    /**
     * 删除会话。
     *
     * @param userId    当前用户
     * @param sessionId 会话 id
     */
    void deleteSession(String userId, Long sessionId);

    /**
     * 发送对话消息。
     *
     * @param userId  当前用户
     * @param request 消息体
     * @return AI 回复
     */
    AiChatResponse send(String userId, AiChatSendRequest request);

    /**
     * 针对单条提醒的 AI 复查。
     *
     * @param userId     当前用户
     * @param reminderId 提醒 id
     * @return AI 结论
     */
    AiChatResponse checkReminder(String userId, Long reminderId);

    /**
     * 针对计划参数的 AI 复查。
     *
     * @param userId  当前用户
     * @param request 计划参数
     * @return AI 结论
     */
    AiChatResponse checkReminderPlan(String userId, CheckReminderPlanRequest request);
}