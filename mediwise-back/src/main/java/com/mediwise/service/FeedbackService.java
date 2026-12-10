package com.mediwise.service;

/**
 * 用户意见反馈提交。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface FeedbackService {

    /**
     * 提交反馈内容。
     *
     * @param userId  当前用户
     * @param content 反馈正文
     */
    void submit(String userId, String content);
}