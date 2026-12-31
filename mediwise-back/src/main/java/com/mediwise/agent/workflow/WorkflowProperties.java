package com.mediwise.agent.workflow;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Agent 工作流（意图路由 + 板块分发）开关与参数，前缀 {@code mediwise.agent.workflow}。
 * <p>提示词见 {@link com.mediwise.agent.config.AgentPromptProperties}，配置在 Nacos。</p>
 *
 * @author mediwise
 * @date 2026/12/17
 */
@Data
@ConfigurationProperties(prefix = "mediwise.agent.workflow")
public class WorkflowProperties {

    /** 是否启用意图路由工作流；关闭时走原有直聊流程 */
    private boolean enabled = true;

    /** 意图识别模型（轻量模型即可） */
    private String routerModel = "deepseek-flash";

    /** 意图识别超时（毫秒） */
    private int routerTimeoutMs = 30_000;

    /** 提醒设置工具 Agent 单次模型调用超时（毫秒），默认 45 秒，避免沿用对话长超时导致 SSE 线程挂起数分钟 */
    private int agentTimeoutMs = 45_000;

    /** 健康知识引导状态保留时长（分钟） */
    private int guideStateTtlMinutes = 30;

    /** 工作流状态存储：redis（默认）/ db（需执行 init_ai_workflow_states.sql） */
    private String stateStore = "redis";

    /** 药品不在知识库时的安全兜底文案，{drug} 会被替换为用户提到的药名 */
    private String drugNotFoundReply = "为了保证用药安全，我只能回答系统中已审核录入的药品。「{drug}」暂未收录，建议咨询医生或药师获取准确信息。你也可以问我其他已收录药品的问题。";

    /** 健康知识引导主题选项（竖线分隔 标签|值，逗号分隔多项） */
    private String guideTopics = "感冒发烧|感冒发烧, 肠胃不适|肠胃不适, 慢病管理|慢病管理, 儿童用药|儿童用药, 其他|其他";

    /** 药品咨询候选确认：最多展示几个候选药品（默认 3 个，另附“都不是”重选入口） */
    private int drugCandidateCount = 3;

    /** 药品候选确认提示语 */
    private String drugConfirmPrompt = "找到了以下药品资料，你想了解的是哪一个？";

    /** 药品候选确认时 quick_reply 的补充说明 */
    private String drugConfirmQuickQuestion = "点选后我会给出该药品的详细说明；如果都不是，请选择最后一项。";

    /** 健康知识首问邀请语 */
    private String healthInviteText = "健康知识涉及面很广，为了给你更准确的解答，先选一个想了解的方向吧～";

    /** 健康主题选择 quick_reply 问题 */
    private String healthTopicQuestion = "你想了解哪方面的健康知识？也可以直接输入你的问题。";

    /** 健康多轮澄清：持续时间问题（{topic} 替换为主题） */
    private String healthDurationQuestion = "关于「{topic}」，想再了解一下：这种情况大概持续多久了？";

    /** 健康多轮澄清：持续时间选项（标签|值，逗号分隔） */
    private String healthDurationOptions = "刚开始|刚开始, 几天了|几天了, 一周以上|一周以上, 说不清|说不清";

    /** 健康回答后的追问问题 */
    private String healthFollowupQuestion = "这个回答对你有帮助吗？还可以继续问我：";

    /** 健康回答后的追问选项（标签|值，逗号分隔；点击后客户端回传 value，以下动作值与下方 value 保持一致） */
    private String healthFollowupOptions = "再详细讲讲|再详细讲讲, 换个健康问题|换个健康问题, 帮我设置用药提醒|帮我设置用药提醒, 结束咨询|结束咨询";

    /** 健康追问选项「再详细讲讲」对应动作值（点击回传 value 比对用，不随展示 label 文案变化失效） */
    private String healthActionMoreOption = "再详细讲讲";
    /** 健康追问选项「换个健康问题」对应动作值 */
    private String healthActionChangeTopicOption = "换个健康问题";
    /** 健康追问选项「帮我设置用药提醒」对应动作值 */
    private String healthActionReminderOption = "帮我设置用药提醒";
    /** 健康追问选项「结束咨询」对应动作值 */
    private String healthActionEndOption = "结束咨询";

    /** 提醒确认卡片选项：确认创建提醒 */
    private String reminderConfirmOption = "确认创建提醒";
    /** 提醒确认卡片选项：放弃当前方案并重新填写 */
    private String reminderReeditOption = "重新填写";
    /** 提醒确认卡片选项：取消本次提醒设置并清除会话状态 */
    private String reminderCancelOption = "取消设置";
    /** 删除提醒确认卡片选项：确认删除提醒 */
    private String reminderDeleteConfirmOption = "确认删除提醒";
    /** 删除提醒确认卡片选项：取消删除并清除会话状态 */
    private String reminderDeleteCancelOption = "取消删除";

    /** 路由器最低置信度，低于该值或最高两类分差不足时不直接分发，向用户追问澄清 */
    private double routerMinConfidence = 0.65;

    /** 意图 scores 中 Top1 与 Top2 的最小允许分差；分差低于该值视为方向歧义，进入用户追问 */
    private double routerAmbiguityMargin = 0.15;

    /** 意图识别是否请求 OpenAI JSON mode（response_format=json_object），第三方不兼容时可关闭 */
    private boolean routerJsonMode = true;

    /** 分诊历史估算 token 预算（中文按字估算），超预算时整条丢弃最老消息，不截断单条正文 */
    private int routerHistoryTokenBudget = 800;

    /** 分诊最多读取的最近历史消息条数 */
    private int routerHistoryMessageCount = 12;

    /** 首次低置信度且模型未给出追问文案时的兜底提问 */
    private String routerFallbackPrompt = "我还不太确定你的具体需求，能多描述一点吗？比如你是想咨询某个药的用法、了解身体不适怎么调理，还是想设置吃药提醒？";

    /** 澄清过程中分诊异常时的降级追问文案（保留已收集的用户补充） */
    private String routerClarifyRetryPrompt = "刚才没太理清你的意思，麻烦再补充一点：你想问的是具体药品（如用法、副作用），还是身体不适的调理方法，或者是吃药提醒？";

    /** 候选不匹配时的选项文案（点击后引导重新输入） */
    private String drugNoMatchOption = "都不是，换个药品";
}
