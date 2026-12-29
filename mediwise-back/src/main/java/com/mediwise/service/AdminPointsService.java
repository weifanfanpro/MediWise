package com.mediwise.service;

import com.mediwise.dto.response.AdminPointsWalletVO;
import com.mediwise.entity.UserPointsLog;

import java.util.List;
import java.util.Map;

/**
 * 管理端积分钱包查询与手工调整服务。
 * <p>积分变动复用 {@link PointsService}，在同一事务内更新钱包余额、写入积分流水（来源 {@code admin_adjust}）并清除 Redis 余额缓存。</p>
 *
 * @author mediwise
 * @date 2026/12/16
 */
public interface AdminPointsService {

    /**
     * 列出全部 App 用户及其积分余额视图，按积分余额降序排列。
     * <p>无钱包记录的用户也会出现在列表中，其 {@code pointsBalance} 视为 0、{@code walletExists=false}，本方法不会为其创建钱包。</p>
     *
     * @return 用户钱包视图列表（含 userId、账号、昵称、手机号、状态、会员等级、余额及钱包是否存在标记）
     */
    List<AdminPointsWalletVO> listWallets();

    /**
     * 查询指定用户的全部积分流水，按创建时间倒序排列。
     *
     * @param userId 目标用户主键，不可为空或纯空白，且必须在用户表中存在
     * @return 该用户的积分流水列表（含 type=earn/spend、正负 delta、source、refId），无流水时返回空列表
     * @throws com.mediwise.common.exception.BizException userId 为空白（{@code USER_ID_REQUIRED}）或用户不存在（{@code USER_NOT_FOUND}）时抛出
     */
    List<UserPointsLog> listLogs(String userId);

    /**
     * 后台手工调整用户积分：{@code points} 为正数时加分、为负数时按绝对值扣减，调整原因写入流水 {@code refId}。
     * <p>委托 PointsService 在事务内执行读-改-写更新（非原子 SQL 自增），成功后删除 Redis 余额缓存；
     * 若触发积分钱包惰性初始化，新钱包初始余额为 1000。</p>
     *
     * @param body 调整参数键值对：{@code userId}（必填，字符串或数字转字符串）、{@code points}（必填，非 0 整数，兼容数字字符串）、{@code reason}（必填非空白，作为流水 refId）
     * @throws com.mediwise.common.exception.BizException body 为 null、userId 缺失或用户不存在、points 缺失/非整数/为 0、reason 为空，或扣减时积分余额不足（{@code POINTS_INSUFFICIENT}）时抛出并回滚事务
     */
    void adjust(Map<String, Object> body);
}
