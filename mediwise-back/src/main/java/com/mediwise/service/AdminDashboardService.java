package com.mediwise.service;

import com.mediwise.entity.UserFeedback;

import java.util.List;
import java.util.Map;

/**
 * 管理端仪表盘与运营操作服务。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AdminDashboardService {

    /**
     * 汇总用户数、订单数、商品数、反馈数。
     *
     * @return 统计键值对
     */
    Map<String, Object> summary();

    /**
     * 用户反馈列表，按创建时间倒序。
     *
     * @return 反馈列表
     */
    List<UserFeedback> feedbacks();
}