package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户实体，对应表 {@code users}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("users")
public class User {

    /** 主键：{@code app_<账号>}，非自增，由业务生成 */
    @TableId(type = IdType.INPUT)
    private String id;

    /** 昵称，注册未填时以账号名兜底 */
    private String nickName;

    /** 头像地址，可为空串 */
    private String avatarUrl;

    /** App 端登录账号（已转小写），库上有唯一索引 uk_users_account */
    private String account;

    /** App 端密码哈希（PBKDF2-HMAC-SHA256 + 盐）；任何接口响应都必须置空 */
    private String passwordHash;

    /** 手机号，暂未用于登录 */
    private String phone;

    /** 邮箱 */
    private String email;

    /** 性别：0 未知 1 男 2 女 */
    private Integer gender;

    /** 账号状态：active 正常 / disabled 禁用（禁止登录，数据保留） */
    private String status;

    /** 会员等级 */
    private String memberLevel;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 最近登录时间，每次登录成功都会刷新 */
    private LocalDateTime lastLoginAt;
}
