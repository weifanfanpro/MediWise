package com.mediwise.agent.workflow;

/**
 * 意图路由分类：用户提问先经意图识别模型归类，再分发到对应板块处理器。
 *
 * @author mediwise
 * @date 2026/12/17
 */
public enum ChatIntent {

    /** 药品咨询：具体药品的用法用量、禁忌、副作用等 */
    DRUG_CONSULT,

    /** 健康知识问答：一般健康知识、症状护理、养生建议 */
    HEALTH_QA,

    /** 用药提醒：设置 / 修改 / 查询 / 删除提醒 */
    REMINDER_SETUP,

    /** 闲聊与通用问题：自然回应，不做拒答限制 */
    CHITCHAT
}
