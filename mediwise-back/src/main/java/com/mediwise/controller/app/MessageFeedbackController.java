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
 */
@RestController
@RequestMapping("/api/app/ai-chat/messages")
@RequiredArgsConstructor
public class MessageFeedbackController {

    private final AiMessageFeedbackMapper feedbackMapper;
    private final ConversationMessageMapper messageMapper;

    @PostMapping("/{messageId}/feedback")
    public R<Void> feedback(HttpServletRequest request,
                            @PathVariable Long messageId,
                            @RequestBody Map<String, Object> body) {
        String userId = CurrentUser.id(request);
        int vote = body.get("vote") == null ? 0 : Integer.parseInt(String.valueOf(body.get("vote")));
        if (vote != 1 && vote != -1) {
            return R.fail(400, VOTE_VALUE_INVALID);
        }
        AiMessageFeedback fb = new AiMessageFeedback();
        fb.setMessageId(messageId);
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
