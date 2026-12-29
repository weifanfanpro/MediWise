package com.mediwise.service;

import com.mediwise.dto.request.CreatePendingRequest;
import com.mediwise.dto.response.FamilyRelationVO;
import com.mediwise.entity.FamilyPendingMedicine;

import java.util.List;

/**
 * 家人绑定与代管药箱待激活流程服务。
 * <p>绑定关系记录归属方 {@code ownerUserId} 与成员方 {@code memberUserId}，状态 {@code accepted} 在权限校验时双向生效；
 * 代管药品采用「先草稿后激活」流程：草稿状态依次为 {@code pending}（待处理）→ {@code activated}（已激活）或 {@code ignored}（已忽略）。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface FamilyService {

    /**
     * 发起家人绑定：直接写入状态为 {@code accepted} 的单向关系记录（当前用户为 owner，对方为 member），无需对方确认。
     * <p>关系落库后，代管权限校验（{@link #ensureAccepted}）对双向访问均生效。事务内落库。</p>
     *
     * @param userId       当前登录用户主键（作为关系中的归属方 ownerUserId）
     * @param targetUserId 对方用户主键（作为关系中的成员 memberUserId），必须存在且不等于本人
     * @throws com.mediwise.common.exception.BizException 绑定本人（{@code CANNOT_BIND_SELF}）、目标用户不存在（{@code TARGET_USER_NOT_FOUND}）或同一 owner+member 已存在绑定记录（{@code ALREADY_BOUND_MEMBER}）时抛出
     */
    void bind(String userId, String targetUserId);

    /**
     * 查询与当前用户相关的全部已生效（{@code accepted}）家人关系列表，按关系主键去重。
     * <p>同时查询当前用户作为 owner 与作为 member 的两个方向；VO 中的昵称与头像取自对方用户资料（对方账号已删除时回退为空串）。</p>
     *
     * @param userId 当前登录用户主键
     * @return 家人关系 VO 列表（含关系 id、ownerUserId、memberUserId、status 及对方昵称头像），无绑定时返回空列表
     */
    List<FamilyRelationVO> getRelations(String userId);

    /**
     * 解除家人绑定关系，按主键物理删除关系记录，事务内提交。
     * <p>仅关系中的归属方（ownerUserId）有权解绑，成员方（memberUserId）无权主动解绑；
     * 解绑后不再具备代管权限，但此前已激活进入药箱的药品与提醒不会被级联删除。</p>
     *
     * @param userId     当前登录用户主键（须等于关系的 ownerUserId）
     * @param relationId 关系主键（family_relations.id）
     * @throws com.mediwise.common.exception.BizException 关系不存在（{@code RELATION_NOT_FOUND}）或当前用户非归属方无权解绑（{@code PERMISSION_UNBIND}）时抛出并回滚事务
     */
    void unbind(String userId, Long relationId);

    /**
     * 为指定归属人创建家人代管待激活药品草稿（含可选用药计划快照），事务内插入。
     * <p>先校验操作人对 {@code request.ownerUserId} 的家庭代管权限；可空字段默认：是否量化 false、单次剂量文本 ""、规则 ""；
     * 草稿初始状态 {@code pending}，{@code draftPlan} 序列化为 JSON 保存，此时不写入正式药箱。</p>
     *
     * @param userId  当前操作人（代管发起人）主键
     * @param request 草稿内容：{@code ownerUserId}（数据归属人，不可为空白）、{@code name}（药名，不可为空白）、可空量化标记/剂量/总量/规则与用药计划 draftPlan
     * @throws com.mediwise.common.exception.BizException 操作人与目标归属人未建立已接受的家庭绑定关系（{@code PERMISSION_FAMILY_ACCESS}）时抛出并回滚事务
     */
    void createPending(String userId, CreatePendingRequest request);

    /**
     * 查询当前用户作为归属人收到的全部代管药品草稿（收件箱），按创建时间倒序排列。
     * <p>返回包含 {@code pending}、{@code activated}、{@code ignored} 在内的全部状态，调用方如需仅展示待处理项需自行按 status 过滤。</p>
     *
     * @param userId 当前登录用户主键（被代管方 ownerUserId）
     * @return 待激活药品草稿实体列表（含历史已处理记录），无记录时返回空列表
     */
    List<FamilyPendingMedicine> getInbox(String userId);

    /**
     * 查询当前用户作为操作人发出的全部代管药品草稿，按创建时间倒序排列。
     *
     * @param userId 当前登录用户主键（代管发起人 actorUserId）
     * @return 我发出的草稿实体列表（含各状态），无记录时返回空列表
     */
    List<FamilyPendingMedicine> getSent(String userId);

    /**
     * 由归属人本人激活一条 {@code pending} 状态的代管草稿：生成正式药箱记录与提醒，并回写草稿状态。
     * <p>同一事务内完成：插入 {@code user_medicines}（owner 为当前用户，actor 保留原代管发起人）→ 若草稿含 {@code draftPlan.times} 则按每个时间点生成一条提醒
     * （共用同一 {@code planId}，开始日期为今天；缺省单次剂量 "1"、单位 "次"、每天重复、餐时 none、开启震动）→ 更新草稿状态为 {@code activated} 并记录激活时间、激活人与药箱 id。任一步失败整体回滚。</p>
     *
     * @param userId 当前登录用户主键（必须是草稿的归属人 ownerUserId 本人）
     * @param id     待激活草稿主键（family_pending_medicines.id）
     * @throws com.mediwise.common.exception.BizException 草稿不存在（{@code FAMILY_PENDING_NOT_FOUND}）、非归属人本人操作（{@code OPERATION_FORBIDDEN}）或状态已非 pending（已激活/已忽略，{@code FAMILY_PENDING_PROCESSED}）时抛出并回滚事务
     */
    void activatePending(String userId, Long id);

    /**
     * 由归属人本人将 {@code pending} 状态的代管草稿标记为已忽略（{@code ignored}），不生成药箱与提醒数据。
     *
     * @param userId 当前登录用户主键（必须是草稿的归属人本人）
     * @param id     待激活草稿主键
     * @throws com.mediwise.common.exception.BizException 草稿不存在（{@code FAMILY_PENDING_NOT_FOUND}）、非归属人本人操作（{@code OPERATION_FORBIDDEN}）或记录已被处理（{@code FAMILY_PENDING_PROCESSED}）时抛出并回滚事务
     */
    void ignorePending(String userId, Long id);

    /**
     * 校验当前操作人对数据归属人的家庭代管权限：本人访问直接通过；非本人时要求双方任一方向存在 {@code accepted} 关系。
     *
     * @param actorUserId 当前登录用户主键
     * @param ownerUserId 数据归属用户主键
     * @throws com.mediwise.common.exception.BizException 非本人操作且双方未建立已接受的家庭绑定关系（{@code PERMISSION_FAMILY_ACCESS}）时抛出
     */
    void ensureAccepted(String actorUserId, String ownerUserId);

    /**
     * 解析看板、药箱、提醒等接口的实际数据归属用户（ownerUserId）。
     * <p>{@code targetUserId} 为 null、纯空白或等于本人时直接返回本人（不查关系表）；否则先通过 {@link #ensureAccepted} 校验家庭关系，再返回目标用户主键。</p>
     *
     * @param actorUserId  当前登录用户主键
     * @param targetUserId 可选代查的家庭成员用户主键
     * @return 实际读写业务数据的归属用户主键（ownerUserId）
     * @throws com.mediwise.common.exception.BizException targetUserId 非本人且未通过家庭代管权限校验（{@code PERMISSION_FAMILY_ACCESS}）时抛出
     */
    String resolveOwnerUserId(String actorUserId, String targetUserId);
}
