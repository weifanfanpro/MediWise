package com.mediwise.service.impl;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import com.mediwise.agent.workflow.ConversationMessageService;
import com.mediwise.agent.workflow.ReminderTools;
import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.agent.workflow.WorkflowStateStore;
import com.mediwise.agent.workflow.WorkflowTraceService;
import com.mediwise.agent.workflow.handler.DrugConsultHandler;
import com.mediwise.agent.workflow.handler.HandlerContext;
import com.mediwise.agent.workflow.handler.ReminderSetupHandler;
import com.mediwise.agent.workflow.handler.WorkflowHandlerSupport;
import com.mediwise.agent.workflow.service.MedicineNameIndexService;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.config.ReminderProperties;
import com.mediwise.dto.request.CreateReminderPlanRequest;
import com.mediwise.dto.request.TakeMedicineRequest;
import com.mediwise.dto.response.ReminderResponse;
import com.mediwise.entity.*;
import com.mediwise.mapper.*;
import com.mediwise.service.FamilyService;
import com.mediwise.service.PointsService;
import com.mediwise.service.ReminderService;
import com.mediwise.service.UserMedicineService;
import com.mediwise.service.impl.ReminderServiceImpl;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 提醒链路重构专项测试：diff 更新复用 id 不删打卡、软停用保留日志、参数前置校验、槽位防重与积分幂等、
 * 模型写工具门禁、customWeekdays 与药名摘要、宿主自然语言确认与 reminder_changed SSE 事件。
 *
 * @author mediwise
 * @date 2026/12/31
 */
class ReminderChainRefactorTest {

    /** 构造计划请求辅助方法 */
    private CreateReminderPlanRequest planReq(Long umId, List<String> times, String mode, List<String> weeks) {
        CreateReminderPlanRequest r = new CreateReminderPlanRequest();
        r.setUserMedicineId(umId);
        r.setTimes(times);
        r.setFrequency(99);
        r.setDoseText("1片");
        r.setRepeatMode(mode);
        r.setCustomWeekdays(weeks);
        r.setMealTiming("after");
        return r;
    }

    @Test
    void create_plan_diff_reuses_ids_disables_removed_and_preserves_logs() {
        ReminderMapper remMapper = mock(ReminderMapper.class);
        ReminderLogMapper logMapper = mock(ReminderLogMapper.class);
        UserMedicineMapper umMapper = mock(UserMedicineMapper.class);
        UserMedicine um = new UserMedicine();
        um.setId(10L);
        um.setOwnerUserId("u1");
        um.setName("布洛芬缓释胶囊");
        when(umMapper.selectById(10L)).thenReturn(um);

        List<Reminder> db = new ArrayList<>();
        Reminder r1 = new Reminder();
        r1.setId(101L);
        r1.setUserMedicineId(10L);
        r1.setTime("08:00");
        r1.setStartDate("2026-12-30");
        r1.setEnabled(true);
        r1.setPlanId("plan_old");
        db.add(r1);
        Reminder r2 = new Reminder();
        r2.setId(102L);
        r2.setUserMedicineId(10L);
        r2.setTime("20:00");
        r2.setStartDate("2026-12-30");
        r2.setEnabled(true);
        r2.setPlanId("plan_old");
        db.add(r2);
        when(remMapper.selectList(any())).thenReturn(db);
        doAnswer(inv -> {
            Reminder row = inv.getArgument(0);
            if (row.getId() == null) {
                row.setId(200L);
            }
            return 1;
        }).when(remMapper).insert(any(Reminder.class));

        ReminderServiceImpl service = new ReminderServiceImpl(remMapper, logMapper, umMapper, umMapper,
                mock(FamilyService.class), mock(PointsService.class), mock(UserMapper.class),
                mock(RedisUtil.class), new ReminderProperties());

        List<ReminderResponse> result = service.createPlan("u1",
                planReq(10L, List.of("08:00", "12:30"), "weekdays", null));

        // 日志一次都不删
        verify(logMapper, never()).delete(any());
        verify(remMapper, never()).delete(any());
        verify(remMapper, never()).deleteById(anyLong());

        assertEquals(2, result.size());
        assertEquals("weekday", result.get(0).getRepeatMode(), "weekdays 复数应归一为 weekday 单数");
        assertEquals(2, result.get(0).getDailyFrequency(), "dailyFrequency 必须与去重后时刻数一致");

        // 原 08:00 行复用且 startDate 保留
        assertEquals(101L, result.get(0).getId());
        assertEquals("2026-12-30", result.get(0).getStartDate());

        // 原 20:00 行软停用而非删除
        boolean oldDisabled = result.stream().noneMatch(r -> r.getId().equals(102L));
        assertTrue(oldDisabled, "移除的时刻不应出现在启用返回列表");
        ArgumentCaptor<Reminder> updCaptor = ArgumentCaptor.forClass(Reminder.class);
        verify(remMapper, atLeastOnce()).updateById(updCaptor.capture());
        boolean has102Disabled = updCaptor.getAllValues().stream()
                .anyMatch(r -> r.getId().equals(102L) && Boolean.FALSE.equals(r.getEnabled()));
        assertTrue(has102Disabled, "被移除的旧时刻应通过 enabled=false 软停用");
    }

    @Test
    void create_plan_rejects_empty_or_bad_times_without_touching_old_rows() {
        ReminderMapper remMapper = mock(ReminderMapper.class);
        UserMedicineMapper umMapper = mock(UserMedicineMapper.class);
        UserMedicine um = new UserMedicine();
        um.setId(10L);
        um.setOwnerUserId("u1");
        when(umMapper.selectById(10L)).thenReturn(um);

        ReminderServiceImpl service = new ReminderServiceImpl(remMapper, mock(ReminderLogMapper.class), umMapper, umMapper,
                mock(FamilyService.class), mock(PointsService.class), mock(UserMapper.class),
                mock(RedisUtil.class), new ReminderProperties());

        assertThrows(BizException.class, () -> service.createPlan("u1", planReq(10L, List.of(), "everyday", null)));
        assertThrows(BizException.class, () -> service.createPlan("u1", planReq(10L, List.of("25:00"), "everyday", null)));
        assertThrows(BizException.class, () -> service.createPlan("u1", planReq(10L, List.of("08:00"), "custom", List.of())));

        verify(remMapper, never()).updateById(any(Reminder.class));
        verify(remMapper, never()).delete(any());
        verify(remMapper, never()).insert(any(Reminder.class));
    }

    @Test
    void delete_and_box_delete_soft_disable_without_deleting_logs() {
        ReminderMapper remMapper = mock(ReminderMapper.class);
        ReminderLogMapper logMapper = mock(ReminderLogMapper.class);
        Reminder r = new Reminder();
        r.setId(5L);
        r.setOwnerUserId("u1");
        r.setEnabled(true);
        when(remMapper.selectById(5L)).thenReturn(r);

        ReminderServiceImpl service = new ReminderServiceImpl(remMapper, logMapper, mock(UserMedicineMapper.class),
                mock(UserMedicineMapper.class), mock(FamilyService.class), mock(PointsService.class),
                mock(UserMapper.class), mock(RedisUtil.class), new ReminderProperties());
        service.delete("u1", 5L);
        service.delete("u1", 5L);

        assertEquals(Boolean.FALSE, r.getEnabled());
        verify(remMapper, times(1)).updateById(r);
        verify(logMapper, never()).delete(any());
        verify(remMapper, never()).deleteById(anyLong());

        // 删药箱条目同样只软停用提醒，不删打卡日志
        UserMedicineMapper umMapper = mock(UserMedicineMapper.class);
        UserMedicine box = new UserMedicine();
        box.setId(10L);
        box.setOwnerUserId("u1");
        when(umMapper.selectById(10L)).thenReturn(box);
        Reminder br = new Reminder();
        br.setEnabled(true);
        when(remMapper.selectList(any())).thenReturn(new ArrayList<>(List.of(br)));
        UserMedicineServiceImpl boxService = new UserMedicineServiceImpl(umMapper, remMapper, logMapper,
                mock(FamilyService.class), mock(com.mediwise.service.MedicineService.class), mock(MedicineLibraryMapper.class));
        boxService.delete("u1", 10L);

        verify(logMapper, never()).delete(any());
        assertEquals(Boolean.FALSE, br.getEnabled());
    }

    @Test
    void take_medicine_writes_snapshots_and_dedupes_by_slot_key_and_db_unique_index() {
        ReminderMapper remMapper = mock(ReminderMapper.class);
        ReminderLogMapper logMapper = mock(ReminderLogMapper.class);
        UserMedicineMapper umMapper = mock(UserMedicineMapper.class);
        PointsService points = mock(PointsService.class);
        UserPointsWallet wallet = new UserPointsWallet();
        wallet.setPointsBalance(100);
        when(points.getWallet("u1")).thenReturn(wallet);

        Reminder r = new Reminder();
        r.setId(101L);
        r.setOwnerUserId("u1");
        r.setUserMedicineId(10L);
        r.setMedicineName("布洛芬缓释胶囊");
        r.setDoseValue("1");
        r.setDoseText("1粒");
        r.setDoseUnit("粒");
        r.setEnabled(true);
        // 用当前时刻保证在打卡窗口内
        r.setTime(new java.text.SimpleDateFormat("HH:mm").format(new java.util.Date()));
        when(remMapper.selectById(101L)).thenReturn(r);
        when(logMapper.selectList(any())).thenReturn(List.of());

        ReminderProperties rp = new ReminderProperties();
        rp.setDueAheadMinutes(30);
        rp.setOverdueAfterMinutes(30);
        ReminderServiceImpl service = new ReminderServiceImpl(remMapper, logMapper, umMapper, umMapper,
                mock(FamilyService.class), points, mock(UserMapper.class), mock(RedisUtil.class), rp);

        TakeMedicineRequest req = new TakeMedicineRequest();
        req.setReminderId(101L);
        Map<String, Object> first = service.takeMedicine("u1", req);
        assertEquals(1, first.get("pointsDelta"));

        ArgumentCaptor<ReminderLog> logCap = ArgumentCaptor.forClass(ReminderLog.class);
        verify(logMapper).insert(logCap.capture());
        ReminderLog savedLog = logCap.getValue();
        assertEquals("布洛芬缓释胶囊", savedLog.getMedicineName());
        assertEquals(r.getTime(), savedLog.getScheduleTime());
        assertEquals("u10_" + r.getTime(), savedLog.getSlotKey());
        verify(points).addPoints(eq("u1"), eq(1), eq("takeMedicine"), contains("u10_"));

        // 模拟并发另一请求撞 uk_log_slot 唯一索引：捕获 DuplicateKeyException 按幂等返回 0 且不再发积分
        when(logMapper.selectList(any())).thenReturn(List.of());
        doThrow(new org.springframework.dao.DuplicateKeyException("uk_log_slot")).when(logMapper).insert(any(ReminderLog.class));
        Map<String, Object> concurrent = service.takeMedicine("u1", req);
        assertEquals(0, concurrent.get("pointsDelta"));
        verify(points, times(1)).addPoints(anyString(), anyInt(), anyString(), anyString());
    }

    @Test
    void points_add_points_dedupes_take_medicine_ref_id() {
        UserPointsLogMapper logMapper = mock(UserPointsLogMapper.class);
        when(logMapper.selectCount(any())).thenReturn(1L);
        PointsServiceImpl ps = new PointsServiceImpl(mock(UserPointsWalletMapper.class), logMapper, mock(RedisUtil.class));
        ps.addPoints("u1", 1, "takeMedicine", "u10_08:00:2026-12-31");
        verify(logMapper, never()).insert(any(UserPointsLog.class));
    }

    @Test
    void tool_gate_only_exposes_propose_tools_and_summary_has_drug_name_and_custom_weekdays() {
        List<String> exposedTools = new ArrayList<>();
        for (Method m : ReminderTools.class.getMethods()) {
            if (m.isAnnotationPresent(Tool.class)) {
                exposedTools.add(m.getName());
            }
        }
        assertFalse(exposedTools.contains("createReminderPlan"), "模型工具集中严禁出现直接写库 createReminderPlan");
        assertFalse(exposedTools.contains("deleteReminder"), "模型工具集中严禁出现直接删除 deleteReminder");
        assertTrue(exposedTools.contains("proposeReminderPlan") && exposedTools.contains("proposeDeleteReminder"));

        UserMedicineMapper umMapper = mock(UserMedicineMapper.class);
        UserMedicine um = new UserMedicine();
        um.setId(12L);
        um.setOwnerUserId("u1");
        um.setName("布洛芬缓释胶囊");
        when(umMapper.selectById(12L)).thenReturn(um);

        ReminderTools tools = new ReminderTools("u1", umMapper, mock(ReminderMapper.class), mock(ReminderService.class),
                null, 1L, mock(UserMedicineService.class), mock(MedicineNameIndexService.class));

        String out = tools.proposeReminderPlan(12L, 2, List.of("20:00", "08:00"), "1片\n带\"引号\"", "custom", "before", List.of("3", "1"));
        String json = out.substring("[[REMINDER_PLAN_CONFIRM]]".length());
        JSONObject obj = JSONUtil.parseObj(json);
        String summary = obj.getStr("summary");
        assertTrue(summary.contains("布洛芬缓释胶囊"), "确认摘要必须展示真实药名而非内部 id");
        assertFalse(summary.contains("药箱id"));
        JSONObject req = obj.getJSONObject("request");
        JSONArray weeks = req.getJSONArray("customWeekdays");
        assertNotNull(weeks, "customWeekdays 必须被完整传入请求");
        assertEquals(List.of("1", "3"), weeks.toList(String.class));
        assertEquals(List.of("08:00", "20:00"), req.getJSONArray("times").toList(String.class));

        // 药箱缺药且模糊名称对应多个药品时不得自动入库
        MedicineNameIndexService index = mock(MedicineNameIndexService.class);
        MedicineLibrary a = new MedicineLibrary();
        a.setId(1L);
        a.setTradeName("阿莫西林克拉维酸钾片");
        a.setGenericName("阿莫西林");
        MedicineLibrary b = new MedicineLibrary();
        b.setId(2L);
        b.setTradeName("阿莫西林胶囊");
        b.setGenericName("阿莫西林");
        when(index.search("阿莫西林", 5)).thenReturn(List.of(a, b));
        UserMedicineService umService = mock(UserMedicineService.class);
        ReminderTools t2 = new ReminderTools("u1", umMapper, mock(ReminderMapper.class), mock(ReminderService.class),
                null, 1L, umService, index);
        String addOut = t2.addMedicineFromLibrary(null, "阿莫西林");
        assertTrue(addOut.contains("确认"));
        verify(umService, never()).addFromLibrary(anyString(), anyLong());
    }

    @Test
    void natural_confirm_executes_card_payload_and_emits_reminder_changed_event() {
        Map<String, String> store = new HashMap<>();
        WorkflowStateStore stateStore = new WorkflowStateStore() {
            @Override public String get(String scene, Long sessionId) { return store.get(scene + ":" + sessionId); }
            @Override public void put(String scene, Long sessionId, String stateJson, int ttlMinutes) { store.put(scene + ":" + sessionId, stateJson); }
            @Override public void delete(String scene, Long sessionId) { store.remove(scene + ":" + sessionId); }
        };
        JSONObject requestObj = JSONUtil.createObj()
                .set("userMedicineId", 10)
                .set("frequency", 2)
                .set("times", List.of("08:00", "20:00"))
                .set("repeatMode", "everyday")
                .set("doseText", "1粒");
        store.put("reminder:1", new com.mediwise.agent.workflow.state.WorkflowState.ReminderState(
                "create", "「布洛芬缓释胶囊」每天 2 次", requestObj, null).serialize());

        ReminderService reminderService = mock(ReminderService.class);
        ReminderResponse r1 = new ReminderResponse();
        r1.setMedicineName("布洛芬缓释胶囊");
        r1.setTime("08:00");
        when(reminderService.createPlan(eq("u1"), any(CreateReminderPlanRequest.class))).thenReturn(List.of(r1));
        OpenAiChatModel agentModel = mock(OpenAiChatModel.class);

        ReminderSetupHandler handler = new ReminderSetupHandler(stateStore, realSupport(), new WorkflowProperties(),
                mock(WorkflowTraceService.class), new AgentPromptProperties(), mock(UserMedicineMapper.class),
                mock(ReminderMapper.class), reminderService, mock(ConversationMessageService.class),
                mock(UserMedicineService.class), mock(MedicineNameIndexService.class), agentModel);

        // 用户未点按钮而是打字「好的，就按这个来」
        TestChannel channel = new TestChannel();
        HandlerContext ctx2 = rebuildCtxWithChannel("好的，就按这个来", channel);

        ChatWorkflowDispatcher.RouteResult res = handler.handle(ctx2);

        assertTrue(res.handled());
        assertTrue(channel.events.stream().anyMatch(e -> e.startsWith("reminder_changed:")), "确认成功必须下发 reminder_changed 事件供 App 刷新闹钟");
        ArgumentCaptor<CreateReminderPlanRequest> cap = ArgumentCaptor.forClass(CreateReminderPlanRequest.class);
        verify(reminderService).createPlan(eq("u1"), cap.capture());
        assertEquals(List.of("08:00", "20:00"), cap.getValue().getTimes(), "执行参数必须与卡片原 request 完全一致");
        assertFalse(store.containsKey("reminder:1"));
        verifyNoInteractions(agentModel);

        // 「重新填写」按钮保留草稿进入 collect 状态且不调用模型
        store.put("reminder:1", new com.mediwise.agent.workflow.state.WorkflowState.ReminderState(
                "create", "「布洛芬缓释胶囊」每天 2 次", requestObj, null).serialize());
        HandlerContext reeditCtx = rebuildCtxWithChannel("重新填写", new TestChannel());
        handler.handle(reeditCtx);
        JSONObject saved = JSONUtil.parseObj(store.get("reminder:1"));
        assertEquals("collect", saved.getStr("kind"));
        assertNotNull(saved.getJSONObject("request").getJSONObject("draftRequest"), "重新填写必须保留结构化草稿参数");
        verifyNoInteractions(agentModel);
    }

    private static class TestChannel implements ChatWorkflowDispatcher.WorkflowEmitter {
        final List<String> events = new ArrayList<>();
        @Override public void sendEvent(String name, String json) { events.add(name + ":" + json); }
        @Override public void sendData(String json) { events.add(json); }
        @Override public void complete() {}
    }

    private HandlerContext rebuildCtxWithChannel(String msg, TestChannel channel) {
        AiChatSession s = new AiChatSession();
        s.setId(1L);
        s.setUserId("u1");
        com.mediwise.dto.request.AiChatSendRequest req = new com.mediwise.dto.request.AiChatSendRequest();
        req.setMessage(msg);
        return HandlerContext.builder()
                .userId("u1").session(s).request(req).emitter(channel).cancelled(new AtomicBoolean(false))
                .reqMsgId(1).respMsgId(2).rateKey("r").drugNameHint("").build();
    }

    private WorkflowHandlerSupport realSupport() {
        return new WorkflowHandlerSupport(new WorkflowProperties(), new AiProperties(),
                mock(RedisUtil.class), mock(AiChatSessionMapper.class),
                mock(ConversationMessageService.class), mock(MedicineLibraryMapper.class));
    }
}
