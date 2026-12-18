package com.mediwise.agent.workflow.state;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;

import java.util.List;

/**
 * 强类型工作流状态基类：统一 JSON 解析/序列化约定，便于后续迁移到状态表。
 *
 * @author mediwise
 * @date 2026/12/18
 */
public abstract class WorkflowState {

    public abstract JSONObject toJson();

    public String serialize() {
        return toJson().toString();
    }

    protected static <T extends WorkflowState> T parse(String raw, java.util.function.Function<JSONObject, T> parser) {
        return parser.apply(JSONUtil.parseObj(raw == null || raw.isBlank() ? "{}" : raw));
    }

    /** 药品咨询：候选确认状态。 */
    public static class DrugState extends WorkflowState {
        public String query;
        public List<String> candidates;

        public DrugState(String query, List<String> candidates) {
            this.query = query;
            this.candidates = candidates;
        }

        public static DrugState from(String raw) {
            return parse(raw, o -> new DrugState(o.getStr("query", ""),
                    JSONUtil.toList(o.getStr("candidates", "[]"), String.class)));
        }

        @Override
        public JSONObject toJson() {
            return JSONUtil.createObj().set("type", "drug").set("query", query).set("candidates", candidates);
        }
    }

    /** 健康知识：主题 / 澄清 / 追问步骤。 */
    public static class HealthState extends WorkflowState {
        public String step;
        public String topic;
        public String duration;

        public HealthState(String step, String topic, String duration) {
            this.step = step;
            this.topic = topic;
            this.duration = duration;
        }

        public static HealthState from(String raw) {
            return parse(raw, o -> new HealthState(o.getStr("step", "TOPIC"),
                    o.getStr("topic", ""), o.getStr("duration", "")));
        }

        @Override
        public JSONObject toJson() {
            return JSONUtil.createObj().set("type", "health").set("step", step)
                    .set("topic", topic).set("duration", duration);
        }
    }

    /** 用药提醒：创建/修改确认 或 删除确认。 */
    public static class ReminderState extends WorkflowState {
        public String kind;
        public String summary;
        public JSONObject request;
        public Long reminderId;

        public ReminderState(String kind, String summary, JSONObject request, Long reminderId) {
            this.kind = kind;
            this.summary = summary;
            this.request = request;
            this.reminderId = reminderId;
        }

        public static ReminderState from(String raw) {
            return parse(raw, o -> new ReminderState(
                    o.getStr("kind", "create"),
                    o.getStr("summary", ""),
                    o.getJSONObject("request"),
                    o.getLong("reminderId")));
        }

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
