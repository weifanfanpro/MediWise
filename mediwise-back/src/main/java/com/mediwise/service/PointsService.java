package com.mediwise.service;

import com.mediwise.entity.UserPointsLog;
import com.mediwise.entity.UserPointsWallet;

import java.util.List;

/**
 * 用户积分钱包与流水。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface PointsService {

    /**
     * 查询积分钱包。
     *
     * @param userId 当前用户
     * @return 钱包
     */
    UserPointsWallet getWallet(String userId);

    /**
     * 积分流水列表。
     *
     * @param userId 当前用户
     * @return 流水
     */
    List<UserPointsLog> getLogs(String userId);

    /**
     * 增加积分。
     *
     * @param userId 用户
     * @param points 分值（正数）
     * @param source 业务来源
     * @param refId  关联 id
     */
    void addPoints(String userId, int points, String source, String refId);

    /**
     * 扣减积分。
     *
     * @param userId 用户
     * @param points 分值（正数，内部记负数）
     * @param source 业务来源
     * @param refId  关联 id
     */
    void deductPoints(String userId, int points, String source, String refId);
}