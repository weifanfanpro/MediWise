package com.mediwise.agent.workflow.handler;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.workflow.ChatIntent;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import org.springframework.stereotype.Component;

import java.util.List;

/** 闲聊 / 通用问答：正常调用模型，不设置板块状态。 */
@Component
public class ChitchatHandler implements WorkflowHandler {

    @Override
    public ChatIntent intent() {
        return ChatIntent.CHITCHAT;
    }

    @Override
    public ChatWorkflowDispatcher.RouteResult handle(HandlerContext context) {
        JSONObject sys = JSONUtil.createObj().set("role", "system").set("content",
                "用户正在进行日常闲聊或通用问答。请以依尼的身份自然、友好地回应，"
                        + "可以聊生活、情绪、常识或一般知识，不需要拒答，也不需要强行转到医疗话题。"
                        + "回答简洁口语化；只有用户主动咨询用药或健康问题时，才提供相应专业建议。");
        return new ChatWorkflowDispatcher.RouteResult(false, null, List.of(sys), null);
    }
}
