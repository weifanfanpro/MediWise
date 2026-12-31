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
     * 药品咨询状态：候选确认（CANDIDATE）或已确认药品上下文（CONFIRMED），支持跨轮围绕同一药品连续追问。
     *
     * @author mediwise
     * @date 2026/12/31
     */
    public static class DrugState extends WorkflowState {
        /** 阶段标识：{@code CANDIDATE}（待确认候选药名）或 {@code CONFIRMED}（已确认当前药品，供后续追问直接复用） */
        public String step;
        /** 用户原始或当前咨询问题，用于确认候选后还原最初问题上下文 */
        public String query;
        /** 候选药品名称列表（仅 CANDIDATE 阶段使用），与展示给用户的候选快捷选项值一一对应 */
        public List<String> candidates;
        /** 已确认药品的 medicine_library 主键（仅 CONFIRMED 阶段有值），用于下轮直读最新 MySQL 详情 */
        public Long confirmedLibraryId;
        /** 已确认药品的展示名称（仅 CONFIRMED 阶段有值），主键查询失效时兜底按名称查询 */
        public String confirmedName;

        /**
         * 构造药品候选确认状态（step 固定为 CANDIDATE）。
         *
         * @param query      用户原始咨询问题
         * @param candidates 候选药品名称列表
         */
        public DrugState(String query, List<String> candidates) {
            this.step = "CANDIDATE";
            this.query = query;
            this.candidates = candidates;
        }

        /**
         * 构造已确认药品上下文状态（step 固定为 CONFIRMED）。
         *
         * @param confirmedLibraryId 已确认药品库主键，可空
         * @param confirmedName      已确认药品展示名
         * @param lastQuery          触发确认的原问题或本轮追问背景
         * @return 已确认态 DrugState 实例
         */
        public static DrugState confirmed(Long confirmedLibraryId, String confirmedName, String lastQuery) {
            DrugState s = new DrugState(lastQuery, List.of());
            s.step = "CONFIRMED";
            s.confirmedLibraryId = confirmedLibraryId;
            s.confirmedName = confirmedName;
            return s;
        }

        /**
         * 从存储的 JSON 字符串恢复药品状态；旧版无 {@code step} 字段的 JSON 自动按 CANDIDATE 解析。
         *
         * @param raw 原始 JSON 字符串，字段缺失时 {@code query} 默认空串、{@code candidates} 默认空列表
         * @return 药品状态
         */
        public static DrugState from(String raw) {
            return parse(raw, o -> {
                String step = o.getStr("step", "CANDIDATE");
                DrugState s;
                if ("CONFIRMED".equals(step)) {
                    s = confirmed(o.getLong("confirmedLibraryId"), o.getStr("confirmedName", ""), o.getStr("query", ""));
                } else {
                    s = new DrugState(o.getStr("query", ""), List.of());
                    cn.hutool.json.JSONArray arr = o.getJSONArray("candidates");
                    s.candidates = arr == null ? List.of() : arr.toList(String.class);
                }
                s.step = step;
                return s;
            });
        }

        /**
         * {@inheritDoc}
         * <p>实现：写入 {@code type="drug"}、{@code step} 及对应阶段的候选或已确认字段。</p>
         */
        @Override
        public JSONObject toJson() {
            JSONObject obj = JSONUtil.createObj().set("type", "drug")
                    .set("step", step == null ? "CANDIDATE" : step)
                    .set("query", query)
                    .set("candidates", candidates == null ? List.of() : candidates);
            if (confirmedLibraryId != null) {
                obj.set("confirmedLibraryId", confirmedLibraryId);
            }
            if (confirmedName != null) {
                obj.set("confirmedName", confirmedName);
            }
            return obj;
        }
    }

    /**
     * 健康知识：主题 / 澄清 / 追问步骤。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    public static class HealthState extends WorkflowState {
        /** 当前多轮步骤：{@code TOPIC}（选择主题）、{@code ASK_DETAIL}（其他类追问具体症状）、{@code CLARIFY}（追问持续时间）、{@code FOLLOWUP}（回答后追问反馈）。 */
        public String step;
        /** 健康症状/主题名称，初始选主题阶段可为空；任何阶段不存字面“其他”充当症状。 */
        public String topic;
        /** 症状持续时间描述（如“三天了”），支持从首句抽取并在后续补充时更新。 */
        public String duration;
        /** 用户最初完整诉求描述，跨轮保留，选预设标签或点「其他」时不被覆盖丢失。 */
        public String query;
        /** 后续补充的症状/背景说明列表（最多 6 条），参与检索与模型上下文。 */
        public List<String> notes = new java.util.ArrayList<>();

        /**
         * 构造健康知识多轮状态；默认将 {@code topic} 同时作为初始 {@code query} 背景，保证旧调用/旧测试上下文完整。
         *
         * @param step     当前步骤标识
         * @param topic    健康主题，可为 {@code null}
         * @param duration 持续时间描述，可为 {@code null}
         */
        public HealthState(String step, String topic, String duration) {
            this.step = step;
            this.topic = topic;
            this.duration = duration;
            this.query = topic == null ? "" : topic;
        }

        /**
         * 从存储的 JSON 字符串恢复健康知识状态；兼容无 {@code query}/{@code notes} 字段的旧 JSON。
         *
         * @param raw 原始 JSON 字符串，字段缺失时 {@code step} 默认 {@code "TOPIC"}，{@code topic}/{@code duration} 默认空串
         * @return 健康知识多轮状态
         */
        public static HealthState from(String raw) {
            return parse(raw, o -> {
                HealthState s = new HealthState(o.getStr("step", "TOPIC"),
                        o.getStr("topic", ""), o.getStr("duration", ""));
                s.query = o.getStr("query", s.topic == null ? "" : s.topic);
                cn.hutool.json.JSONArray notesArr = o.getJSONArray("notes");
                s.notes = notesArr == null ? new java.util.ArrayList<>()
                        : new java.util.ArrayList<>(notesArr.toList(String.class));
                return s;
            });
        }

        /**
         * {@inheritDoc}
         * <p>实现：写入 {@code type="health"} 及步骤、主题、时长、原始诉求与补充说明。</p>
         */
        @Override
        public JSONObject toJson() {
            return JSONUtil.createObj().set("type", "health").set("step", step)
                    .set("topic", topic).set("duration", duration)
                    .set("query", query == null ? "" : query)
                    .set("notes", notes == null ? List.of() : notes);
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

    /**
     * 路由澄清状态：意图不明确时持续向用户追问并累积补充，直到能确定链路或用户主动退出。
     *
     * @author mediwise
     * @date 2026/12/30
     */
    public static class RouterClarifyState extends WorkflowState {
        /** 是否处于待澄清状态；true 时下一轮优先进入澄清循环 */
        public boolean pending = true;
        /** 用户在澄清过程中的各轮原话补充（按时间顺序） */
        public List<String> utterances = new java.util.ArrayList<>();
        /** AI 已发出的澄清问题列表，用于约束后续追问不重复旧问题 */
        public List<String> askedQuestions = new java.util.ArrayList<>();
        /** 上一轮发出的澄清问题原文 */
        public String lastQuestion = "";
        /** 上一轮随问题下发的候选方向，点选 label 时直接取 query 作为完整语义 */
        public List<ClarifyCandidate> candidates = new java.util.ArrayList<>();
        /** 澄清过程中已识别的药品名提示（去重） */
        public List<String> drugNames = new java.util.ArrayList<>();

        /**
         * 从状态存储 JSON 恢复路由澄清状态；兼容旧版仅含 {@code original} 字段的 router 状态。
         *
         * @param raw 状态 JSON 字符串，空值按 {@code {}} 解析
         * @return 非 null 的路由澄清状态对象
         */
        public static RouterClarifyState from(String raw) {
            return parse(raw, o -> {
                RouterClarifyState s = new RouterClarifyState();
                s.pending = o.getBool("pending", true);
                cn.hutool.json.JSONArray uttArr = o.getJSONArray("utterances");
                if (uttArr != null && !uttArr.isEmpty()) {
                    s.utterances = new java.util.ArrayList<>(uttArr.toList(String.class));
                } else if (o.getStr("original") != null && !o.getStr("original").isBlank()) {
                    s.utterances.add(o.getStr("original"));
                }
                cn.hutool.json.JSONArray askedArr = o.getJSONArray("askedQuestions");
                if (askedArr != null && !askedArr.isEmpty()) {
                    s.askedQuestions = new java.util.ArrayList<>(askedArr.toList(String.class));
                }
                s.lastQuestion = o.getStr("lastQuestion", "");
                cn.hutool.json.JSONArray drugArr = o.getJSONArray("drugNames");
                if (drugArr != null && !drugArr.isEmpty()) {
                    s.drugNames = new java.util.ArrayList<>(drugArr.toList(String.class));
                }
                List<JSONObject> candObjs = o.getJSONArray("candidates") == null
                        ? List.of() : o.getJSONArray("candidates").toList(JSONObject.class);
                for (JSONObject co : candObjs) {
                    if (co == null) {
                        continue;
                    }
                    String label = co.getStr("label", "");
                    if (label.isBlank()) {
                        continue;
                    }
                    ClarifyCandidate c = new ClarifyCandidate();
                    c.label = label;
                    c.query = co.getStr("query", label);
                    c.intent = co.getStr("intent", "");
                    s.candidates.add(c);
                }
                return s;
            });
        }

        /**
         * {@inheritDoc}
         * <p>实现：写入 {@code type="router"} 及澄清累积上下文与候选列表。</p>
         */
        @Override
        public JSONObject toJson() {
            java.util.List<JSONObject> candArr = new java.util.ArrayList<>();
            if (candidates != null) {
                for (ClarifyCandidate c : candidates) {
                    candArr.add(JSONUtil.createObj().set("label", c.label)
                            .set("query", c.query).set("intent", c.intent));
                }
            }
            return JSONUtil.createObj().set("type", "router")
                    .set("pending", pending)
                    .set("utterances", utterances == null ? List.of() : utterances)
                    .set("askedQuestions", askedQuestions == null ? List.of() : askedQuestions)
                    .set("lastQuestion", lastQuestion == null ? "" : lastQuestion)
                    .set("candidates", candArr)
                    .set("drugNames", drugNames == null ? List.of() : drugNames);
        }
    }

    /**
     * 澄清追问附带的候选方向：界面展示短文案 label，点选后使用完整语义 query 消除歧义。
     *
     * @author mediwise
     * @date 2026/12/30
     */
    public static class ClarifyCandidate {
        /** 按钮展示短文案 */
        public String label = "";
        /** 补全后的完整语义，用于直接分发或参与重新分类 */
        public String query = "";
        /** 该候选对应的预期意图（ChatIntent 枚举名，可空表示仍需重新判断） */
        public String intent = "";
    }
}
