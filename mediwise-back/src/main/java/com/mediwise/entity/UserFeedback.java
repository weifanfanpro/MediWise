package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户意见反馈，对应表 {@code user_feedbacks}。
 * <p>保存提交时的用户昵称与头像快照；状态、优先级、类型在 App 提交时依赖数据库默认值。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("user_feedbacks")
public class UserFeedback {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 提交反馈的用户 id（关联 users.id，无外键约束）；数据库允许 null */
    private String userId;

    /** 提交时用户昵称快照；查不到用户时写入空串，后续改名不影响本记录 */
    private String nickName;

    /** 提交时用户头像 URL 快照；无头像时为空串 */
    private String avatarUrl;

    /** 反馈类型：功能建议 / BUG反馈 / 体验优化 / 咨询求助 / 投诉建议 / 其他，默认“其他” */
    private String type;

    /** 处理优先级：低 / 中 / 高 / 紧急，默认“中” */
    private String priority;

    /** 用户反馈正文内容（TEXT）；可为 null（数据库未加 NOT NULL） */
    private String content;

    /** 反馈截图 URL 的 JSON 数组字符串；无附图或未上传时为 null */
    private String images;

    /** 处理状态：待处理 / 处理中 / 已回复 / 已关闭，默认“待处理” */
    private String status;

    /** 管理员回复内容；未回复时为空串 */
    private String reply;

    /** 回复人标识（管理员账号或姓名）；未回复时为空串 */
    private String repliedBy;

    /** 回复时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss）；未回复时为 null */
    private LocalDateTime repliedAt;

    /** 提交日期字符串，格式 {@code yyyy-MM-dd}（Asia/Shanghai），供前端直接展示/分组 */
    private String date;

    /** 提交时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;
}
