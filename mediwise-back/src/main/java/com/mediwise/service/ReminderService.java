package com.mediwise.service;

import com.mediwise.dto.request.CreateReminderPlanRequest;
import com.mediwise.dto.request.TakeMedicineRequest;
import com.mediwise.dto.response.ReminderResponse;

import java.util.List;
import java.util.Map;

/**
 * 用药提醒计划与服药打卡服务。
 * <p>提醒按 {@code ownerUserId}（数据归属人）与 {@code userMedicineId}（药箱条目）组织，同一批计划共用 {@code planId} 分组；
 * 打卡日志按提醒 id 与中国时区日期（yyyy-MM-dd）记录。查看类接口支持已绑定家人代查（走家庭关系校验），而创建、覆盖、删除与打卡仅限归属人本人操作。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface ReminderService {

    /**
     * 为指定药箱条目创建（全量覆盖）提醒计划，事务内完成删旧建新。
     * <p>覆盖语义：先查出该药箱条目原有的全部提醒并删除其关联的全部打卡日志（历史打卡记录随之清除），再删除旧提醒；
     * 随后按 {@code request.times} 逐个时间点插入新提醒（新 {@code planId}，共享同一批次）：开始日期取今天（若当前时刻已过该时间点则顺延为明天）；
     * 缺省值：单次剂量 "1"、单位 "次"、重复模式 {@code everyday}、餐时 {@code none}、铃声 false、震动 true。最后回写药箱条目的文字规则摘要 {@code rule}。</p>
     *
     * @param userId  当前登录用户主键（必须是该药箱条目的归属人 ownerUserId 本人）
     * @param request 计划参数：{@code userMedicineId}（药箱条目 id）、{@code times}（HH:mm 时间点列表）、频次 frequency、剂量/重复模式/自定义星期/餐时等
     * @return 新建并落库的提醒出参列表（按请求 {@code times} 顺序），{@code times} 为空时返回空列表（旧提醒仍会被清空）
     * @throws com.mediwise.common.exception.BizException 药箱条目不存在（{@code MEDICINE_NOT_FOUND}）或条目不属于当前用户（{@code PERMISSION_OPERATE_MEDICINE}，家人代管方也不能代建计划）时抛出并回滚事务
     */
    List<ReminderResponse> createPlan(String userId, CreateReminderPlanRequest request);

    /**
     * 查询提醒列表（本人或已绑定家人的提醒），按计划服药时间 {@code time} 升序排列。
     *
     * @param userId       当前登录用户主键
     * @param targetUserId 可选代查的家人用户主键；为 null、空白或等于本人时查本人
     * @return 提醒出参列表，无提醒时返回空列表
     * @throws com.mediwise.common.exception.BizException 指定 targetUserId 但双方未建立已接受（accepted）的家庭绑定关系时抛出
     */
    List<ReminderResponse> list(String userId, String targetUserId);

    /**
     * 带归属校验的提醒详情查询：本人可直接查看；非本人记录需当前用户与提醒归属人存在已接受的家庭绑定关系。
     *
     * @param userId 当前登录用户主键
     * @param id     提醒主键（reminders.id）
     * @return 提醒出参（非 null）
     * @throws com.mediwise.common.exception.BizException 提醒不存在（{@code REMINDER_NOT_FOUND}）或非本人且未绑定家人（{@code PERMISSION_FAMILY_ACCESS}）时抛出
     */
    ReminderResponse getById(String userId, Long id);

    /**
     * 删除指定提醒并级联删除该提醒下的全部服药打卡日志，事务内提交。
     * <p>仅提醒归属人本人可删除，已绑定的家人只有查看权限、无权删除。</p>
     *
     * @param userId 当前登录用户主键（须等于提醒的 ownerUserId）
     * @param id     提醒主键（reminders.id）
     * @throws com.mediwise.common.exception.BizException 提醒不存在（{@code REMINDER_NOT_FOUND}）或当前用户非归属人（{@code PERMISSION_DELETE_REMINDER}）时抛出并回滚事务
     */
    void delete(String userId, Long id);

    /**
     * 服药打卡：在允许打卡时间窗口内为当前用户的提醒记录当日已服，扣减药箱余量（若可量化）并奖励积分，事务内提交。
     * <p>业务边界与幂等规则：</p>
     * <ul>
     *   <li>仅提醒归属人本人可打卡；日期缺省取中国时区今天，显式传入的 {@code date} 必须等于今天（仅支持当日补打卡/打卡，不支持跨天）。</li>
     *   <li>幂等：同一提醒、同一日期、同一归属人已有打卡日志时直接返回成功且 {@code pointsDelta=0}，不重复加积分或扣库存。</li>
     *   <li>窗口：当前时刻须在计划时刻前 {@code dueAheadMinutes} 分钟至后 {@code overdueAfterMinutes} 分钟之间，过早或过晚均拒绝。</li>
     *   <li>副作用：写入打卡日志；若药箱条目可量化且有总量文本，按单次剂量扣减库存余量（最低为 0，解析异常仅记 warn 日志不回滚打卡）；发放打卡奖励积分 {@code TAKE_MEDICINE_POINTS}=1（source={@code takeMedicine}，refId=提醒 id）。</li>
     * </ul>
     *
     * @param userId  当前登录用户主键（提醒归属人本人）
     * @param request 打卡参数：{@code reminderId}（提醒 id，必填）、{@code date}（日期 yyyy-MM-dd，须为当天；缺省回退今天）
     * @return 打卡结果 Map：{@code ok}=true、{@code pointsDelta}（本次实际加分，重复打卡为 0，首次成功为 1）、{@code pointsBalance}（当前积分余额）
     * @throws com.mediwise.common.exception.BizException 提醒不存在、非归属人本人打卡（{@code PERMISSION_OPERATE_REMINDER}）、打卡日期非今天（{@code CHECKIN_TODAY_ONLY}）、提醒时间无效（{@code REMINDER_TIME_INVALID}）、未到打卡窗口或过晚逾期（{@code CHECKIN_OVERDUE}）时抛出并回滚事务
     */
    Map<String, Object> takeMedicine(String userId, TakeMedicineRequest request);

    /**
     * 按药箱条目主键查询其关联的全部提醒列表（未显式排序），并校验查看权限。
     * <p>权限规则：若该条目下无提醒则直接返回空列表（不额外校验条目是否存在或归属）；有提醒时取首条提醒的归属人判断，非本人记录需满足已绑定家人关系。</p>
     *
     * @param userId          当前登录用户主键
     * @param userMedicineId  药箱条目主键（user_medicines.id）
     * @return 该药箱条目对应的提醒出参列表（可能为空列表）
     * @throws com.mediwise.common.exception.BizException 条目存在提醒但归属他人且双方未建立已接受的家庭绑定关系（{@code PERMISSION_FAMILY_ACCESS}）时抛出
     */
    List<ReminderResponse> getByUserMedicineId(String userId, Long userMedicineId);
}
