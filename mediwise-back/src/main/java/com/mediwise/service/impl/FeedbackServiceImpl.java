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
 * 用户意见反馈服务实现。
 * <p>实现：关联用户资料后写入反馈表。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class FeedbackServiceImpl implements FeedbackService {

    /** 用户反馈 Mapper，负责反馈记录落库 */
    private final UserFeedbackMapper feedbackMapper;
    /** 用户 Mapper，查询提交人昵称与头像 */
    private final UserMapper userMapper;

    /**
     * {@inheritDoc}
     * <p>实现：读取提交人当前昵称与头像冗余为快照（用户不存在时回退为空串），日期字段取中国时区当天日期（yyyy-MM-dd），单条插入反馈表。</p>
     *
     * @param userId  当前用户
     * @param content 反馈正文
     */
    @Override
    public void submit(String userId, String content) {
        User user = userMapper.selectById(userId);
        UserFeedback feedback = new UserFeedback();
        feedback.setUserId(userId);
        // 冗余存储提交时的昵称与头像快照，用户后续改资料不影响该条反馈展示
        feedback.setNickName(user != null ? user.getNickName() : "");
        feedback.setAvatarUrl(user != null ? user.getAvatarUrl() : "");
        feedback.setContent(content);
        feedback.setDate(ChinaTimeUtil.todayString());
        feedback.setCreatedAt(LocalDateTime.now());
        feedbackMapper.insert(feedback);
    }
}
