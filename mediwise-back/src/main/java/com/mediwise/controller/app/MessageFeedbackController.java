package com.mediwise.controller.app;

import com.mediwise.agent.workflow.AiMessageFeedback;
import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.entity.ConversationMessage;
import com.mediwise.mapper.AiMessageFeedbackMapper;
import com.mediwise.mapper.ConversationMessageMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * AI 消息反馈：点赞/点踩，用于运营统计与误判分析。
 * <p>统一前缀 {@code /api/app/ai-chat/messages}，需登录态。每次提交直接新增一条反馈记录（不做更新覆盖）。</p>
 *
 * @author mediwise
 * @date 2026/12/29
 */
@RestController
@RequestMapping("/api/app/ai-chat/messages")
@RequiredArgsConstructor
public class MessageFeedbackController {

    /** AI 消息反馈表 Mapper */
    private final AiMessageFeedbackMapper feedbackMapper;
    /** 会话消息表 Mapper，用于反查反馈所属会话 ID */
    private final ConversationMessageMapper messageMapper;

    /**
     * 对指定 AI 消息提交点赞或点踩反馈。
     *
     * @param request   当前请求，用于获取提交人用户 ID
     * @param messageId 路径参数：被反馈的消息主键（{@code conversation_messages} 主键）
     * @param body      请求体：{@code vote}（必填，{@code 1}=点赞、{@code -1}=点踩）、可选 {@code reason}（点踩原因文本）
     * @return 成功时返回空成功响应；{@code vote} 非 1/-1（或缺失）时返回业务码 400 与提示文案（HTTP 状态仍为 200）
     */
    @PostMapping("/{messageId}/feedback")
    public R<Void> feedback(HttpServletRequest request,
                            @PathVariable Long messageId,
                            @RequestBody Map<String, Object> body) {
        String userId = CurrentUser.id(request);
        // vote 约定：1 赞、-1 踩；其余取值一律拒绝，不入库
        int vote = body.get("vote") == null ? 0 : Integer.parseInt(String.valueOf(body.get("vote")));
        if (vote != 1 && vote != -1) {
            return R.fail(400, VOTE_VALUE_INVALID);
        }
        AiMessageFeedback fb = new AiMessageFeedback();
        fb.setMessageId(messageId);
        // 消息不存在时 sessionId 落 null，不阻断反馈提交
        ConversationMessage msg = messageMapper.selectById(messageId);
        fb.setSessionId(msg == null ? null : msg.getSessionId());
        fb.setUserId(userId);
        fb.setVote(vote);
        fb.setReason(body.get("reason") == null ? null : String.valueOf(body.get("reason")));
        fb.setCreatedAt(LocalDateTime.now());
        feedbackMapper.insert(fb);
        return R.ok();
    }
}
