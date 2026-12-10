package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户意见反馈，对应表 {@code user_feedbacks}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("user_feedbacks")
public class UserFeedback {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 提交用户 */
    private String userId;

    /** 提交时昵称快照 */
    private String nickName;

    /** 头像快照 */
    private String avatarUrl;

    /** 反馈类型 */
    private String type;

    /** 优先级 */
    private String priority;

    /** 反馈内容 */
    private String content;

    /** 附图 JSON */
    private String images;

    /** 处理状态 */
    private String status;

    /** 回复内容 */
    private String reply;

    /** 回复人 */
    private String repliedBy;

    /** 回复时间 */
    private LocalDateTime repliedAt;

    /** 展示用日期 */
    private String date;

    /** 创建时间 */
    private LocalDateTime createdAt;
}