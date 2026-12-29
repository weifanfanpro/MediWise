package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.entity.UserFeedback;
import com.mediwise.mapper.MallOrderMapper;
import com.mediwise.mapper.MallProductMapper;
import com.mediwise.mapper.UserFeedbackMapper;
import com.mediwise.mapper.UserMapper;
import com.mediwise.service.AdminDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理端仪表盘与运营操作服务实现。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class AdminDashboardServiceImpl implements AdminDashboardService {

    /** App 用户 Mapper，用于统计用户总数。 */
    private final UserMapper userMapper;

    /** 商城订单 Mapper，用于统计订单总数。 */
    private final MallOrderMapper orderMapper;

    /** 商城商品 Mapper，用于统计商品总数。 */
    private final MallProductMapper productMapper;

    /** 用户反馈 Mapper，用于统计反馈总数与查询反馈列表。 */
    private final UserFeedbackMapper feedbackMapper;

    /**
     * {@inheritDoc}
     * <p>实现：分别全表统计并返回 totalUsers、totalOrders、totalProducts、totalFeedbacks 四个计数键。</p>
     */
    @Override
    public Map<String, Object> summary() {
        Map<String, Object> data = new HashMap<>();
        data.put("totalUsers", userMapper.selectCount(null));
        data.put("totalOrders", orderMapper.selectCount(null));
        data.put("totalProducts", productMapper.selectCount(null));
        data.put("totalFeedbacks", feedbackMapper.selectCount(null));
        return data;
    }

    /**
     * {@inheritDoc}
     * <p>实现：查询全部用户反馈，按 created_at 倒序排列。</p>
     */
    @Override
    public List<UserFeedback> feedbacks() {
        return feedbackMapper.selectList(
                new LambdaQueryWrapper<UserFeedback>()
                        .orderByDesc(UserFeedback::getCreatedAt));
    }
}