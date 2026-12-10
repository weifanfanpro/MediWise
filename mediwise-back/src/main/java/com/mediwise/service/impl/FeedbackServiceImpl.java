package com.mediwise.service.impl;

import com.mediwise.common.util.ChinaTimeUtil;
import com.mediwise.entity.User;
import com.mediwise.entity.UserFeedback;
import com.mediwise.mapper.UserFeedbackMapper;
import com.mediwise.mapper.UserMapper;
import com.mediwise.service.FeedbackService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * {@inheritDoc}
 * <p>实现：关联用户资料后写入反馈表。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class FeedbackServiceImpl implements FeedbackService {

    private final UserFeedbackMapper feedbackMapper;
    private final UserMapper userMapper;

    @Override
    public void submit(String userId, String content) {
        User user = userMapper.selectById(userId);
        UserFeedback feedback = new UserFeedback();
        feedback.setUserId(userId);
        feedback.setNickName(user != null ? user.getNickName() : "");
        feedback.setAvatarUrl(user != null ? user.getAvatarUrl() : "");
        feedback.setContent(content);
        feedback.setDate(ChinaTimeUtil.todayString());
        feedback.setCreatedAt(LocalDateTime.now());
        feedbackMapper.insert(feedback);
    }
}
