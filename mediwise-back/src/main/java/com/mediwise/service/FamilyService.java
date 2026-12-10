package com.mediwise.service;

import com.mediwise.dto.request.CreatePendingRequest;
import com.mediwise.dto.response.FamilyRelationVO;
import com.mediwise.entity.FamilyPendingMedicine;

import java.util.List;

/**
 * 家人绑定与代管药箱待激活流程。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface FamilyService {

    /**
     * 发起家人绑定。
     *
     * @param userId       当前用户
     * @param targetUserId 对方用户 id
     */
    void bind(String userId, String targetUserId);

    /**
     * 查询已绑定家人关系列表。
     *
     * @param userId 当前用户
     * @return 关系 VO 列表
     */
    List<FamilyRelationVO> getRelations(String userId);

    /**
     * 解除绑定。
     *
     * @param userId     当前用户
     * @param relationId 关系主键
     */
    void unbind(String userId, Long relationId);

    /**
     * 为家人创建待激活药品草稿。
     *
     * @param userId  操作人
     * @param request 草稿内容
     */
    void createPending(String userId, CreatePendingRequest request);

    /**
     * 待激活收件箱。
     *
     * @param userId 当前用户（被代管方）
     * @return 待处理列表
     */
    List<FamilyPendingMedicine> getInbox(String userId);

    /**
     * 我发出的待激活记录。
     *
     * @param userId 当前用户
     * @return 已发送列表
     */
    List<FamilyPendingMedicine> getSent(String userId);

    /**
     * 激活家人代管的药品草稿。
     *
     * @param userId 当前用户
     * @param id     待激活记录 id
     */
    void activatePending(String userId, Long id);

    /**
     * 忽略家人代管草稿。
     *
     * @param userId 当前用户
     * @param id     待激活记录 id
     */
    void ignorePending(String userId, Long id);

    /**
     * 校验 actor 对 owner 的家庭代操权限；本人访问直接通过。
     *
     * @param actorUserId 当前登录用户
     * @param ownerUserId 数据归属用户
     */
    void ensureAccepted(String actorUserId, String ownerUserId);

    /**
     * 解析看板/药箱/提醒等接口的数据归属用户。
     * <p>{@code targetUserId} 为空或等于本人时返回本人；否则先 {@link #ensureAccepted} 再返回目标用户。</p>
     *
     * @param actorUserId  当前登录用户
     * @param targetUserId 可选，代查的家庭成员用户主键
     * @return 实际读写数据的 ownerUserId
     */
    String resolveOwnerUserId(String actorUserId, String targetUserId);
}