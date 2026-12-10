package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.entity.UserFeedback;
import com.mediwise.mapper.MallOrderMapper;
import com.mediwise.mapper.MallProductMapper;
import com.mediwise.mapper.UserFeedbackMapper;
import com.mediwise.mapper.UserMapper;
import com.mediwise.service.AdminDashboardService;
import com.mediwise.service.PointsService;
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

    private final UserMapper userMapper;
    private final MallOrderMapper orderMapper;
    private final MallProductMapper productMapper;
    private final UserFeedbackMapper feedbackMapper;
    private final PointsService pointsService;

    /**
     * {@inheritDoc}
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
     */
    @Override
    public List<UserFeedback> feedbacks() {
        return feedbackMapper.selectList(
                new LambdaQueryWrapper<UserFeedback>()
                        .orderByDesc(UserFeedback::getCreatedAt));
    }

    /**
     * {@inheritDoc}
     * <p>实现：复用 PointsService，流水类型 admin_adjust。</p>
     */
    @Override
    public void adjustPoints(Map<String, Object> body) {
        String userId = (String) body.get("userId");
        Integer points = (Integer) body.get("points");
        String reason = (String) body.get("reason");
        if (points > 0) {
            pointsService.addPoints(userId, points, "admin_adjust", reason);
        } else if (points < 0) {
            pointsService.deductPoints(userId, -points, "admin_adjust", reason);
        }
    }
}