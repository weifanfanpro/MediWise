package com.mediwise.service;

/**
 * 用户意见反馈提交服务。
 * <p>反馈写入 {@code user_feedbacks} 表（注意表名为复数）；提交时冗余保存昵称与头像快照，用户后续改资料不影响已提交反馈。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface FeedbackService {

    /**
     * 提交一条用户意见反馈并落库。
     * <p>自动从用户表读取当前昵称与头像作为快照（用户不存在时回退为空串）；日期字段 {@code date} 取中国时区当天日期（yyyy-MM-dd）；
     * 反馈类型（默认“其他”）、优先级（默认“中”）与处理状态依赖数据库默认值，正文内容原样写入。</p>
     *
     * @param userId  提交人用户主键（由登录态解析，不要求用户在库中仍存在）
     * @param content 反馈正文（非空与长度约束由控制器/DTO 层校验）
     */
    void submit(String userId, String content);
}
