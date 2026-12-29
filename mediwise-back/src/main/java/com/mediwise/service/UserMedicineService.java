package com.mediwise.service;

import com.mediwise.dto.request.AddMedicineRequest;
import com.mediwise.dto.request.UpdateUserMedicineRequest;
import com.mediwise.dto.response.UserMedicineDetailVO;
import com.mediwise.entity.UserMedicine;

import java.util.List;

/**
 * 用户药箱服务：药箱条目的增删改查及其与 {@code medicines} 药品档案的同步。
 * <p>药箱条目区分归属人 {@code ownerUserId}（药箱主人）与操作人 {@code actorUserId}（添加人，家人代管时与 owner 不同）。
 * 查看权限：本人或已绑定（accepted）家人可查看；修改与删除权限：仅归属人本人可操作。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface UserMedicineService {

    /**
     * 向本人或家人药箱添加药品，事务内执行；按去重规则命中已有条目时直接返回已有记录而不重复插入。
     * <p>归属解析：{@code request.targetUserId} 非空且非本人时校验家庭绑定关系后加入对方药箱，否则加入本人药箱。
     * 去重规则：优先按 {@code ownerUserId + medicineId} 去重（medicineId 非空时）；{@code medicineId} 为 null 时按 {@code ownerUserId + name} 去重。
     * 新建时若 {@code medicineId} 为 null（手动录入），先在 {@code medicines} 表创建对应药品档案再关联药箱条目；
     * 规则文本 {@code rule} 优先取用户备注、为空回落用量摘要、仍为空则写默认提示文案“请根据医生建议设置详细用药规则”。</p>
     *
     * @param userId  当前操作人主键（记录为条目 actorUserId）
     * @param request 添加参数：药名 name、可选 medicineId（关联已有药档）、targetUserId（可选代管目标人）、量化标记、剂量、总量、适应症、用法等
     * @return 新增的药箱条目或去重命中的已有药箱条目（非 null）
     * @throws com.mediwise.common.exception.BizException {@code request.targetUserId} 非本人且未通过家庭绑定权限校验（{@code PERMISSION_FAMILY_ACCESS}）时抛出并回滚事务
     */
    UserMedicine add(String userId, AddMedicineRequest request);

    /**
     * 从公共药品资料库选药加入当前用户本人药箱，事务内执行。
     * <p>读取资料库条目并映射为添加请求（药名优先取商品名 tradeName、为空回落通用名 genericName），随后委托 {@link #add(String, AddMedicineRequest)}：
     * 因生成的请求不带 {@code medicineId}，去重按归属人+药名进行（不通过 {@code medicineId} 去重），命中同名药箱条目时返回已有条目。</p>
     *
     * @param userId    当前登录用户主键（只加入本人药箱，不支持传入 targetUserId）
     * @param libraryId 公共药品资料库自增主键（medicine_library.id）
     * @return 新增或已存在的药箱条目（非 null）
     * @throws com.mediwise.common.exception.BizException 资料库条目不存在（{@code LIBRARY_MEDICINE_NOT_FOUND}）或商品名与通用名均为空白无法生成药名（{@code MEDICINE_NAME_EMPTY}）时抛出并回滚事务
     */
    UserMedicine addFromLibrary(String userId, Long libraryId);

    /**
     * 查询药箱条目列表（本人或已绑定家人），按创建时间 {@code createdAt} 倒序排列。
     *
     * @param userId       当前登录用户主键
     * @param targetUserId 可选代查的家人用户主键；为 null、空白或等于本人时查本人
     * @return 药箱条目实体列表，药箱为空时返回空列表
     * @throws com.mediwise.common.exception.BizException 指定 targetUserId 但双方未建立已接受（accepted）的家庭绑定关系时抛出
     */
    List<UserMedicine> list(String userId, String targetUserId);

    /**
     * 按主键直接查询药箱条目，<b>不做任何归属或权限校验</b>，仅限内部模块或已在上层做过权限控制的路径调用。
     *
     * @param id 药箱条目自增主键（user_medicines.id）
     * @return 药箱条目实体（非 null）
     * @throws com.mediwise.common.exception.BizException 药箱条目不存在（{@code MEDICINE_NOT_FOUND}）时抛出
     */
    UserMedicine getById(Long id);

    /**
     * 带归属校验的药箱条目查询：本人直接返回；非本人条目须当前用户与条目归属人存在已接受的家庭绑定关系（家人可查看）。
     *
     * @param userId 当前登录用户主键
     * @param id     药箱条目自增主键
     * @return 药箱条目实体（非 null）
     * @throws com.mediwise.common.exception.BizException 药箱条目不存在（{@code MEDICINE_NOT_FOUND}）或非本人且未绑定家人（{@code PERMISSION_FAMILY_ACCESS}）时抛出
     */
    UserMedicine getById(String userId, Long id);

    /**
     * 查询药箱条目详情 VO（合并药箱基础字段与关联的 {@code medicines} 药档字段）。
     * <p>先执行与 {@link #getById(String, Long)} 相同的归属/家人关系校验；字段取值上药档（archive）的非空白值优先于药箱字段，药档缺失（不存在）时不抛错仍返回药箱基础信息。</p>
     *
     * @param userId 当前登录用户主键（本人或已绑定家人均可查看）
     * @param id     药箱条目自增主键
     * @return 药箱详情 VO（含药箱 id、ownerUserId、medicineId、药名、规则、剂量、余量、适应症、禁忌等合并字段）
     * @throws com.mediwise.common.exception.BizException 药箱条目不存在（{@code MEDICINE_NOT_FOUND}）或无查看权限（{@code PERMISSION_FAMILY_ACCESS}）时抛出
     */
    UserMedicineDetailVO getDetail(String userId, Long id);

    /**
     * 更新药箱条目并同步（或补建）关联的 {@code medicines} 药品档案，事务内提交。
     * <p>仅药箱归属人本人可修改（家人即使有查看权也不能修改）。名称去首尾空白；不可量化时 {@code totalAmountText} 强制置为 null；
     * {@code rule} 按“用户规则 → 用量摘要 → 默认提示文案”顺序兜底。若原条目无 {@code medicineId} 则新建药档并回填关联，否则同步更新已有药档指定字段。</p>
     *
     * @param userId  当前登录用户主键（必须是药箱条目归属人本人）
     * @param id      药箱条目自增主键
     * @param request 更新参数：{@code name} 必填（非空由 DTO 校验）、量化标记、单次剂量、总量、规则、适应症、用法用量等
     * @return 更新后的药箱详情 VO（合并药档最新字段）
     * @throws com.mediwise.common.exception.BizException 药箱条目不存在（{@code MEDICINE_NOT_FOUND}）或当前用户非归属人（{@code PERMISSION_MODIFY_MEDICINE}）时抛出并回滚事务
     */
    UserMedicineDetailVO update(String userId, Long id, UpdateUserMedicineRequest request);

    /**
     * 从药箱删除药品并级联删除其关联的提醒与打卡日志，事务内提交。
     * <p>仅归属人本人可删除。执行顺序：删除该条目下全部提醒对应的打卡日志 → 删除该条目的全部提醒 → 删除药箱条目本身；
     * <b>不删除</b>关联的 {@code medicines} 药品档案（档案可能被其他用户药箱共享）。</p>
     *
     * @param userId 当前登录用户主键（须等于条目 ownerUserId）
     * @param id     药箱条目自增主键
     * @throws com.mediwise.common.exception.BizException 药箱条目不存在（{@code MEDICINE_NOT_FOUND}）或当前用户非归属人（{@code PERMISSION_DELETE_MEDICINE}）时抛出并回滚事务
     */
    void delete(String userId, Long id);
}
