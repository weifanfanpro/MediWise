package com.mediwise.service;

import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.dto.request.CheckReminderPlanRequest;
import com.mediwise.dto.response.AiChatResponse;
import com.mediwise.entity.AiChatSession;

import java.util.List;

public interface AiChatService {
    List<AiChatSession> getSessions(String userId);
    AiChatSession getSessionDetail(String userId, Long sessionId);
    void deleteSession(String userId, Long sessionId);
    AiChatResponse send(String userId, AiChatSendRequest request);
    AiChatResponse checkReminder(String userId, Long reminderId);
    AiChatResponse checkReminderPlan(String userId, CheckReminderPlanRequest request);
}
