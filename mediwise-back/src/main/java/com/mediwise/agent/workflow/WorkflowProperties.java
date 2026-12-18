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

    /** 健康知识引导状态保留时长（分钟） */
    private int guideStateTtlMinutes = 30;

    /** 药品不在知识库时的安全兜底文案，{drug} 会被替换为用户提到的药名 */
    private String drugNotFoundReply = "为了保证用药安全，我只能回答系统中已审核录入的药品。「{drug}」暂未收录，建议咨询医生或药师获取准确信息。你也可以问我其他已收录药品的问题。";

    /** 健康知识引导主题选项（竖线分隔 标签|值，逗号分隔多项） */
    private String guideTopics = "感冒发烧|感冒发烧, 肠胃不适|肠胃不适, 慢病管理|慢病管理, 儿童用药|儿童用药, 其他|其他";

    /** 药品咨询候选确认：最多展示几个候选药品 */
    private int drugCandidateCount = 5;

    /** 药品候选确认提示语 */
    private String drugConfirmPrompt = "找到了以下药品资料，你想了解的是哪一个？";

    /** 候选不匹配时的选项文案（点击后引导重新输入） */
    private String drugNoMatchOption = "都不是，换个药品";

    /** 已明确药名时，全库语义补充候选的最低相似度（防未收录药名被弱相关药品顶替） */
    private double drugBroadMatchScore = 0.75;
}
