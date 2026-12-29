package com.mediwise.agent.workflow.state;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;

import java.util.List;

/**
 * 强类型工作流状态基类：统一 JSON 解析/序列化约定，便于后续迁移到状态表。
 * <p>序列化后的 JSON 带 {@code type} 判别字段（{@code drug}/{@code health}/{@code reminder}）。</p>
 *
 * @author mediwise
 * @date 2026/12/18
 */
public abstract class WorkflowState {

    /**
     * 将当前状态转换为 JSON 对象。
     *
     * @return 包含 {@code type} 判别字段及业务字段的 JSON 对象
     */
    public abstract JSONObject toJson();

    /**
     * 将当前状态序列化为紧凑 JSON 字符串，用于写入状态存储。
     *
     * @return 状态 JSON 字符串
     */
    public String serialize() {
        return toJson().toString();
    }

    /**
     * 将状态存储中的原始 JSON 字符串解析为具体状态对象。
     *
     * @param <T>    目标状态类型
     * @param raw    原始 JSON 字符串，为 {@code null} 或空白时按空对象 {@code "{}"} 处理（由解析器填默认值）
     * @param parser 将 JSON 对象转换为具体状态对象的函数
     * @return 解析后的强类型状态对象
     */
    protected static <T extends WorkflowState> T parse(String raw, java.util.function.Function<JSONObject, T> parser) {
        return parser.apply(JSONUtil.parseObj(raw == null || raw.isBlank() ? "{}" : raw));
    }

    /**
     * 药品咨询：候选确认状态。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    public static class DrugState extends WorkflowState {
        /** 用户原始咨询问题，用于确认候选后恢复原问题上下文。 */
        public String query;
        /** 候选药品名称列表，与展示给用户的候选快捷选项值一一对应。 */
        public List<String> candidates;

        /**
         * 构造药品候选确认状态。
         *
         * @param query      用户原始咨询问题
         * @param candidates 候选药品名称列表
         */
        public DrugState(String query, List<String> candidates) {
            this.query = query;
            this.candidates = candidates;
        }

        /**
         * 从存储的 JSON 字符串恢复药品候选状态。
         *
         * @param raw 原始 JSON 字符串，字段缺失时 {@code query} 默认空串、{@code candidates} 默认空列表
         * @return 药品候选确认状态
         */
        public static DrugState from(String raw) {
            return parse(raw, o -> new DrugState(o.getStr("query", ""),
                    JSONUtil.toList(o.getStr("candidates", "[]"), String.class)));
        }

        /**
         * {@inheritDoc}
         * <p>实现：写入 {@code type="drug"}、{@code query} 与 {@code candidates}。</p>
         */
        @Override
        public JSONObject toJson() {
            return JSONUtil.createObj().set("type", "drug").set("query", query).set("candidates", candidates);
        }
    }

    /**
     * 健康知识：主题 / 澄清 / 追问步骤。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    public static class HealthState extends WorkflowState {
        /** 当前多轮步骤：{@code TOPIC}（选择主题）、{@code CLARIFY}（追问持续时间）、{@code FOLLOWUP}（回答后追问反馈）。 */
        public String step;
        /** 健康知识主题名称，初始选主题阶段可为 {@code null} 或空串。 */
        public String topic;
        /** 症状持续时间描述（如“几天了”），仅在进入澄清/追问后可能有值。 */
        public String duration;

        /**
         * 构造健康知识多轮状态。
         *
         * @param step     当前步骤标识
         * @param topic    健康主题，可为 {@code null}
         * @param duration 持续时间描述，可为 {@code null}
         */
        public HealthState(String step, String topic, String duration) {
            this.step = step;
            this.topic = topic;
            this.duration = duration;
        }

        /**
         * 从存储的 JSON 字符串恢复健康知识状态。
         *
         * @param raw 原始 JSON 字符串，字段缺失时 {@code step} 默认 {@code "TOPIC"}，{@code topic}/{@code duration} 默认空串
         * @return 健康知识多轮状态
         */
        public static HealthState from(String raw) {
            return parse(raw, o -> new HealthState(o.getStr("step", "TOPIC"),
                    o.getStr("topic", ""), o.getStr("duration", "")));
        }

        /**
         * {@inheritDoc}
         * <p>实现：写入 {@code type="health"}、{@code step}、{@code topic} 与 {@code duration}。</p>
         */
        @Override
        public JSONObject toJson() {
            return JSONUtil.createObj().set("type", "health").set("step", step)
                    .set("topic", topic).set("duration", duration);
        }
    }

    /**
     * 用药提醒：创建/修改确认 或 删除确认。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    public static class ReminderState extends WorkflowState {
        /** 待确认操作类型：{@code create}（创建/修改提醒计划）或 {@code delete}（删除提醒）。 */
        public String kind;
        /** 展示给用户确认的提醒摘要文案。 */
        public String summary;
        /** 创建/修改提醒的请求参数 JSON，仅 {@code kind="create"} 时有值，其余为 {@code null}。 */
        public JSONObject request;
        /** 待删除提醒 id，仅 {@code kind="delete"} 时有值，其余为 {@code null}。 */
        public Long reminderId;

        /**
         * 构造提醒确认状态。
         *
         * @param kind      操作类型：{@code create} 或 {@code delete}
         * @param summary   提醒摘要文案
         * @param request   创建/修改提醒请求 JSON，删除确认时传 {@code null}
         * @param reminderId 待删除提醒 id，创建确认时传 {@code null}
         */
        public ReminderState(String kind, String summary, JSONObject request, Long reminderId) {
            this.kind = kind;
            this.summary = summary;
            this.request = request;
            this.reminderId = reminderId;
        }

        /**
         * 从存储的 JSON 字符串恢复提醒确认状态。
         *
         * @param raw 原始 JSON 字符串，字段缺失时 {@code kind} 默认 {@code "create"}、{@code summary} 默认空串，其余为 {@code null}
         * @return 提醒确认状态
         */
        public static ReminderState from(String raw) {
            return parse(raw, o -> new ReminderState(
                    o.getStr("kind", "create"),
                    o.getStr("summary", ""),
                    o.getJSONObject("request"),
                    o.getLong("reminderId")));
        }

        /**
         * {@inheritDoc}
         * <p>实现：写入 {@code type="reminder"}、{@code kind} 与 {@code summary}，仅非 {@code null} 时写入 {@code request} 和 {@code reminderId}。</p>
         */
        @Override
        public JSONObject toJson() {
            JSONObject obj = JSONUtil.createObj().set("type", "reminder")
                    .set("kind", kind).set("summary", summary);
            if (request != null) {
                obj.set("request", request);
            }
            if (reminderId != null) {
                obj.set("reminderId", reminderId);
            }
            return obj;
        }
    }
}
