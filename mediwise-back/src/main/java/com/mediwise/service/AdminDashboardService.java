package com.mediwise.service;

import com.mediwise.entity.UserFeedback;

import java.util.List;
import java.util.Map;

/**
 * 管理端仪表盘与运营概览服务。
 * <p>提供全平台核心指标计数与全量用户反馈查询；接口本身不做权限校验，访问控制由上层管理端鉴权拦截保证。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AdminDashboardService {

    /**
     * 汇总平台用户、商城订单、商城商品、用户反馈的总记录数（含禁用用户、下架商品与各状态订单）。
     *
     * @return 统计键值对，固定包含 {@code totalUsers}、{@code totalOrders}、{@code totalProducts}、{@code totalFeedbacks} 四个 Long 计数键
     */
    Map<String, Object> summary();

    /**
     * 查询全部用户反馈列表，按创建时间 {@code createdAt} 倒序排列（不分页，含全部处理状态）。
     *
     * @return 反馈实体列表，包含提交时的昵称与头像快照；无反馈时返回空列表
     */
    List<UserFeedback> feedbacks();
}
