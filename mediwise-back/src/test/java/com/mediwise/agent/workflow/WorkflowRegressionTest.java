package com.mediwise.agent.workflow;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.service.AgentRagChatService;
import com.mediwise.agent.workflow.handler.ChitchatHandler;
import com.mediwise.agent.workflow.handler.DrugConsultHandler;
import com.mediwise.agent.workflow.handler.HandlerContext;
import com.mediwise.agent.workflow.handler.HealthQaHandler;
import com.mediwise.agent.workflow.handler.ReminderSetupHandler;
import com.mediwise.agent.workflow.handler.WorkflowHandlerSupport;
import com.mediwise.agent.workflow.service.DrugKnowledgeQueryService;
import com.mediwise.agent.workflow.service.MedicineNameIndexService;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.dto.response.ReminderResponse;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.MedicineLibraryMapper;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.ReminderService;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 工作流固定回归用例：问候 / 未收录药 / 候选确认 / 健康引导 / 提醒确认。
 * <p>全部使用 Mock，不依赖 DeepSeek、Qdrant、MySQL、Redis。</p>
 *
 * @author mediwise
 * @date 2026/12/18
 */
class WorkflowRegressionTest {

    /**
     * 测试用事件捕获发射器：记录工作流推送的全部事件名称与 JSON 报文，便于断言回复文本与事件类型。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    static class CapturingEmitter implements ChatWorkflowDispatcher.WorkflowEmitter {
        /** 按顺序记录的事件列表，每个元素为 [事件名, JSON 报文] */
        final List<String[]> events = new ArrayList<>();
        /** 发射器是否已完成关闭标记 */
        boolean completed;

        /**
         * 记录指定名称的事件报文。
         *
         * @param name 事件名称
         * @param json 事件 JSON 报文
         */
        @Override
        public void sendEvent(String name, String json) {
            events.add(new String[]{name, json});
        }

        /**
         * 以固定事件名 {@code data} 记录数据报文。
         *
         * @param json 数据 JSON 报文
         */
        @Override
        public void sendData(String json) {
            events.add(new String[]{"data", json});
        }

        /**
         * 将完成标记置为 true，表示流式输出结束。
         */
        @Override
        public void complete() {
            completed = true;
        }

        /**
         * 汇总所有 data 事件中 response.fragments 内 type 为 RESPONSE 的文本片段。
         *
         * @return 拼接后的模型回复正文文本
         */
        String content() {
            StringBuilder sb = new StringBuilder();
            for (String[] e : events) {
                if (!"data".equals(e[0])) continue;
                JSONObject obj = JSONUtil.parseObj(e[1]);
                if (!(obj.get("v") instanceof JSONObject v)) continue;
                JSONObject resp = v.getJSONObject("response");
                if (resp != null) {
                    JSONArray frags = resp.getJSONArray("fragments");
                    for (int i = 0; i < frags.size(); i++) {
                        JSONObject f = frags.getJSONObject(i);
                        if ("RESPONSE".equals(f.getStr("type"))) sb.append(f.getStr("content", ""));
                    }
                }
            }
            return sb.toString();
        }

        /**
         * 判断是否推送过指定名称的事件。
         *
         * @param name 事件名称
         * @return 存在同名事件时返回 true，否则返回 false
         */
        boolean hasEvent(String name) {
            return events.stream().anyMatch(e -> name.equals(e[0]));
        }
    }

    /**
     * 构造无药品名提示的测试上下文。
     *
     * @param message 用户输入消息文本
     * @return 初始化完成的 HandlerContext 实例
     */
    private HandlerContext context(String message) {
        return context(message, "");
    }

    /**
     * 构造携带固定测试会话与取消标记的处理器上下文。
     *
     * @param message      用户输入消息文本
     * @param drugNameHint 药品名称提示，可为空字符串
     * @return 初始化完成的 HandlerContext 实例
     */
    private HandlerContext context(String message, String drugNameHint) {
        // 准备最小可用的会话与请求对象，避免依赖数据库
        AiChatSession session = new AiChatSession();
        session.setId(1L);
        session.setUserId("app_test");
        session.setTitle("测试会话");
        session.setMessages("[]");
        AiChatSendRequest req = new AiChatSendRequest();
        req.setMessage(message);
        return HandlerContext.builder()
                .userId("app_test")
                .session(session)
                .request(req)
                .emitter(new CapturingEmitter())
                .cancelled(new AtomicBoolean(false))
                .reqMsgId(1)
                .respMsgId(2)
                .rateKey("ai:rate:app_test")
                .rateCountBefore(null)
                .drugNameHint(drugNameHint)
                .build();
    }

    /**
     * 构造基于纯 Mock 依赖的工作流处理器公共支撑对象。
     *
     * @return WorkflowHandlerSupport 实例
     */
    private WorkflowHandlerSupport support() {
        // Redis 与会话 Mapper 均使用空行为 Mock，避免触碰外部中间件
        RedisUtil redisUtil = mock(RedisUtil.class);
        AiChatSessionMapper sessionMapper = mock(AiChatSessionMapper.class);
        return new WorkflowHandlerSupport(new WorkflowProperties(), new AiProperties(), redisUtil, sessionMapper,
                mock(ConversationMessageService.class), mock(com.mediwise.mapper.MedicineLibraryMapper.class));
    }

    /**
     * 验证日常问候闲聊不被拒答：闲聊处理器标记未接管，并追加包含“不需要拒答”的引导系统提示。
     */
    @Test
    void chitchat_is_not_rejected() {
        ChitchatHandler handler = new ChitchatHandler(new AgentPromptProperties());
        ChatWorkflowDispatcher.RouteResult result = handler.handle(context("你好"));
        // 断言不直接截断流程（交由后续模型回答）且注入防拒答提示词
        assertFalse(result.handled());
        assertEquals(1, result.extraSystemMessages().size());
        assertTrue(result.extraSystemMessages().get(0).getStr("content").contains("不需要拒答"));
    }

    /**
     * 验证咨询未收录药品时返回安全兜底文案并直接接管流程，不推送药品卡片事件。
     */
    @Test
    void unlisted_drug_returns_safety_reply() {
        // 模拟药品检索无候选结果且无历史工作流状态
        DrugKnowledgeQueryService drugQuery = mock(DrugKnowledgeQueryService.class);
        when(drugQuery.searchDrugCandidates(anyString(), anyInt())).thenReturn(List.of());
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(anyString(), anyLong())).thenReturn(null);
        DrugConsultHandler handler = new DrugConsultHandler(
                drugQuery, store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class));

        HandlerContext ctx = context("阿莫西林胶囊怎么吃", "阿莫西林胶囊");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        // 断言返回仅回答已审核药品的安全提示，且不发出 drug_card 事件
        assertTrue(result.handled());
        CapturingEmitter emitter = (CapturingEmitter) ctx.emitter();
        assertTrue(emitter.content().contains("只能回答系统中已审核录入的药品"));
        assertFalse(emitter.hasEvent("drug_card"));
    }

    /**
     * 验证用户确认药品候选后推送 drug_card 卡片事件，流程放行交由模型作答但跳过向量检索，并注入原始问题与用药安全提示。
     */
    @Test
    void drug_candidate_confirmation_emits_card_and_returns_pass() {
        // 预置 Redis 中的候选确认状态与 MySQL 药品详情查询结果
        DrugKnowledgeQueryService drugQuery = mock(DrugKnowledgeQueryService.class);
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("drug"), anyLong())).thenReturn(
                JSONUtil.createObj().set("query", "感冒灵怎么吃")
                        .set("candidates", List.of("999复方感冒灵颗粒")).toString());
        MedicineLibrary lib = new MedicineLibrary();
        lib.setId(100L);
        lib.setTradeName("999复方感冒灵颗粒");
        lib.setGenericName("复方感冒灵颗粒");
        lib.setIndication("感冒");
        lib.setDosageSummary("一次1袋，一日3次");
        when(drugQuery.getDrugByName("999复方感冒灵颗粒")).thenReturn(lib);
        when(drugQuery.formatDrugDetail(lib)).thenReturn("【商品名称】999复方感冒灵颗粒\n【适应症】感冒\n【用法用量】一次1袋，一日3次");
        DrugConsultHandler handler = new DrugConsultHandler(
                drugQuery, store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class));

        HandlerContext ctx = context("999复方感冒灵颗粒");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        // 断言放行模型作答、跳过通用向量 RAG、卡片字段正确且提示词包含原问题与约束
        assertFalse(result.handled());
        assertTrue(result.skipVectorRag());
        assertNotNull(result.drugCard());
        assertEquals("999复方感冒灵颗粒", result.drugCard().getStr("name"));
        assertEquals("100", result.drugCard().getStr("libraryId"));
        String sysContent = result.extraSystemMessages().get(0).getStr("content");
        assertTrue(sysContent.contains("感冒灵怎么吃"));
        assertTrue(sysContent.contains("不得编造"));
        assertTrue(sysContent.contains("遵医嘱"));
        assertTrue(((CapturingEmitter) ctx.emitter()).hasEvent("drug_card"));
    }

    /**
     * 验证药品候选召回不受旧版知识库同步状态（not_in_kb）限制，MySQL 命中多候选时接管流程并推送快捷回复。
     */
    @Test
    void drug_candidate_recalls_mysql_regardless_of_legacy_kb_status() {
        // 构造状态为 not_in_kb 的药品库记录作为候选结果
        DrugKnowledgeQueryService drugQuery = mock(DrugKnowledgeQueryService.class);
        MedicineLibrary lib = new MedicineLibrary();
        lib.setId(7L);
        lib.setStatus("not_in_kb");
        lib.setTradeName("布洛芬缓释胶囊");
        lib.setGenericName("布洛芬");
        when(drugQuery.searchDrugCandidates(anyString(), anyInt())).thenReturn(List.of(lib));
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(anyString(), anyLong())).thenReturn(null);
        DrugConsultHandler handler = new DrugConsultHandler(
                drugQuery, store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class));

        HandlerContext ctx = context("布洛芬怎么吃", "布洛芬");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        // 断言按药名候选分支处理并发出快捷回复事件
        assertTrue(result.handled());
        CapturingEmitter emitter = (CapturingEmitter) ctx.emitter();
        assertTrue(emitter.hasEvent("quick_reply"));
        verify(drugQuery).searchDrugCandidates(eq("布洛芬"), anyInt());
    }

    /**
     * 验证确认药品候选时 MySQL 已查不到该药（候选失效），返回“暂未收录”兜底回复且不推送卡片。
     */
    @Test
    void drug_confirm_mysql_miss_returns_not_found_without_card() {
        // 预置候选确认状态，但模拟药品详情查询返回 null
        DrugKnowledgeQueryService drugQuery = mock(DrugKnowledgeQueryService.class);
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("drug"), anyLong())).thenReturn(
                JSONUtil.createObj().set("query", "这个怎么用")
                        .set("candidates", List.of("指南药")).toString());
        when(drugQuery.getDrugByName("指南药")).thenReturn(null);
        DrugConsultHandler handler = new DrugConsultHandler(
                drugQuery, store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class));

        HandlerContext ctx = context("指南药");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        // 断言兜底文案提示未收录且无药品卡片
        assertTrue(result.handled());
        CapturingEmitter emitter = (CapturingEmitter) ctx.emitter();
        assertTrue(emitter.content().contains("暂未收录"));
        assertFalse(emitter.hasEvent("drug_card"));
        verify(drugQuery).getDrugByName("指南药");
    }

    /**
     * 验证 MySQL 药品候选查询 SQL 不拼接 status 过滤条件，not_in_kb 状态药品同样可以被检索返回。
     */
    @Test
    void mysql_drug_query_does_not_filter_by_kb_sync_status() {
        // 初始化 MyBatis-Plus 实体表元数据以便生成 SQL 片段
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new org.apache.ibatis.builder.MapperBuilderAssistant(
                        new com.baomidou.mybatisplus.core.MybatisConfiguration(), ""),
                MedicineLibrary.class);
        MedicineNameIndexService indexService = mock(MedicineNameIndexService.class);
        MedicineLibraryMapper mapper = mock(MedicineLibraryMapper.class);
        when(indexService.search("布洛芬", 5)).thenReturn(List.of());
        MedicineLibrary notInKb = new MedicineLibrary();
        notInKb.setId(9L);
        notInKb.setStatus("not_in_kb");
        notInKb.setTradeName("布洛芬片");
        when(mapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(notInKb));

        DrugKnowledgeQueryService service = new DrugKnowledgeQueryService(indexService, mapper);
        List<MedicineLibrary> result = service.searchDrugCandidates("布洛芬", 5);

        assertEquals(1, result.size());
        assertEquals(9L, result.get(0).getId());
        // 通过查询包装器捕获器校验 SQL 条件不包含 status，但包含药品关键词参数
        ArgumentCaptor<LambdaQueryWrapper<MedicineLibrary>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mapper).selectList(captor.capture());
        String sqlSegment = captor.getValue().getSqlSegment();
        assertFalse(sqlSegment.toLowerCase().contains("status"));
        assertTrue(captor.getValue().getParamNameValuePairs().containsValue("布洛芬"));
    }

    /**
     * 验证健康问答首轮无历史状态时接管流程，推送主题澄清快捷回复并写入健康工作流状态。
     */
    @Test
    void health_first_turn_emits_topic_quick_reply() {
        // 模拟健康状态存储为空，触发首轮主题追问分支
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("health"), anyLong())).thenReturn(null);
        HealthQaHandler handler = new HealthQaHandler(
                store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class),
                mock(AgentRagChatService.class));

        HandlerContext ctx = context("最近总是失眠");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        // 断言已接管并推送 quick_reply，同时持久化了 health 状态
        assertTrue(result.handled());
        CapturingEmitter emitter = (CapturingEmitter) ctx.emitter();
        assertTrue(emitter.hasEvent("quick_reply"));
        verify(store).put(eq("health"), anyLong(), anyString(), anyInt());
    }

    /**
     * 验证健康澄清阶段命中向量知识库时，将带标题、来源与相似度的检索上下文注入系统提示，并跳过外层默认向量检索。
     */
    @Test
    void health_clarify_enhances_answer_with_qdrant_hits() {
        // 预置 CLARIFY 阶段状态与主题“失眠”，Mock 向量检索命中一条健康指南片段
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("health"), anyLong())).thenReturn(
                new com.mediwise.agent.workflow.state.WorkflowState.HealthState("CLARIFY", "失眠", null).serialize());
        AgentRagChatService rag = mock(AgentRagChatService.class);
        TextSegment segment = TextSegment.from("规律作息、睡前减少屏幕暴露有助于改善睡眠",
                new Metadata(Map.of("title", "睡眠卫生指南", "kb_type", "health_guide", "source", "健康科普专栏")));
        when(rag.retrieve(anyString())).thenReturn(List.of(new EmbeddingMatch<>(0.82, "p-1", null, segment)));
        when(rag.formatHitsContext(anyList())).thenCallRealMethod();
        HealthQaHandler handler = new HealthQaHandler(
                store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class), rag);

        ChatWorkflowDispatcher.RouteResult result = handler.handle(context("几天了"));

        // 断言放行作答、跳过默认 RAG，且注入的提示词包含完整检索片段与元数据格式
        assertFalse(result.handled());
        assertTrue(result.skipVectorRag());
        String sysContent = result.extraSystemMessages().get(0).getStr("content");
        assertTrue(sysContent.contains("【知识库检索结果】"));
        assertTrue(sysContent.contains("睡眠卫生指南"));
        assertTrue(sysContent.contains("健康科普专栏"));
        assertTrue(sysContent.contains("相似度=0.820"));
        assertTrue(sysContent.contains("规律作息"));
        verify(rag).retrieve(contains("失眠"));
    }

    /**
     * 验证健康澄清阶段向量检索无命中时平滑降级为常规健康知识提示词，不拼接知识库检索结果段。
     */
    @Test
    void health_clarify_falls_back_to_default_prompt_without_rag_hits() {
        // 预置 CLARIFY 状态，模拟 RAG 检索返回空列表
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("health"), anyLong())).thenReturn(
                new com.mediwise.agent.workflow.state.WorkflowState.HealthState("CLARIFY", "失眠", null).serialize());
        AgentRagChatService rag = mock(AgentRagChatService.class);
        when(rag.retrieve(anyString())).thenReturn(List.of());
        HealthQaHandler handler = new HealthQaHandler(
                store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class), rag);

        ChatWorkflowDispatcher.RouteResult result = handler.handle(context("一周以上"));

        assertFalse(result.handled());
        assertTrue(result.skipVectorRag());
        String sysContent = result.extraSystemMessages().get(0).getStr("content");
        assertTrue(sysContent.contains("请结合常规健康知识作答"));
        assertFalse(sysContent.contains("【知识库检索结果】"));
    }

    /**
     * 验证健康随访（FOLLOWUP）状态下使用历史健康主题与当前追问拼接检索词调用 RAG。
     */
    @Test
    void health_followup_queries_rag_with_topic_context() {
        // 预置包含主题“失眠”与上一轮问题的 FOLLOWUP 状态
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("health"), anyLong())).thenReturn(
                new com.mediwise.agent.workflow.state.WorkflowState.HealthState("FOLLOWUP", "失眠", "几天了").serialize());
        AgentRagChatService rag = mock(AgentRagChatService.class);
        when(rag.retrieve(anyString())).thenReturn(List.of());
        HealthQaHandler handler = new HealthQaHandler(
                store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class), rag);

        ChatWorkflowDispatcher.RouteResult result = handler.handle(context("睡前能喝牛奶吗"));

        // 校验检索词同时包含主题与本轮问题，且提示词保留追问原文
        assertFalse(result.handled());
        verify(rag).retrieve(argThat(q -> q.contains("失眠") && q.contains("睡前能喝牛奶吗")));
        assertTrue(result.extraSystemMessages().get(0).getStr("content").contains("睡前能喝牛奶吗"));
    }

    /**
     * 验证用户确认创建用药提醒时消费待确认请求并调用提醒服务落库，回复提醒创建成功。
     */
    @Test
    void reminder_confirmation_creates_plan() {
        // 构造每日 3 次的待确认提醒 JSON 状态，Mock 提醒创建服务返回成功结果
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        String pending = JSONUtil.createObj()
                .set("summary", "每日3次 07:30/12:30/18:30")
                .set("request", JSONUtil.createObj()
                        .set("userMedicineId", 10)
                        .set("frequency", 3)
                        .set("times", List.of("07:30", "12:30", "18:30"))
                        .set("doseText", "1袋")
                        .set("repeatMode", "everyday")
                        .set("mealTiming", "after")).toString();
        when(store.get(eq("reminder"), anyLong())).thenReturn(pending);
        ReminderService reminderService = mock(ReminderService.class);
        ReminderResponse r1 = new ReminderResponse();
        r1.setMedicineName("999复方感冒灵颗粒");
        r1.setTime("07:30");
        r1.setDoseText("1袋");
        when(reminderService.createPlan(anyString(), any())).thenReturn(List.of(r1));

        ReminderSetupHandler handler = new ReminderSetupHandler(
                store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class),
                mock(AgentPromptProperties.class), mock(UserMedicineMapper.class),
                mock(ReminderMapper.class), reminderService, mock(ConversationMessageService.class),
                mock(com.mediwise.service.UserMedicineService.class),
                mock(com.mediwise.agent.workflow.service.MedicineNameIndexService.class),
                mock(OpenAiChatModel.class));

        HandlerContext ctx = context("确认创建提醒");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        // 断言流程已接管、回复成功文案，且提醒计划以当前用户 ID 创建
        assertTrue(result.handled());
        assertTrue(((CapturingEmitter) ctx.emitter()).content().contains("提醒创建成功"));
        verify(reminderService).createPlan(eq("app_test"), any());
    }
}
