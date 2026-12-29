package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理端积分列表行：用户信息 + 钱包余额。
 * <p>用于管理后台积分列表展示，按积分余额倒序排列；用户尚无积分钱包时以 0 分占位展示。</p>
 *
 * @author mediwise
 * @date 2026/12/16
 */
@Data
@Builder
public class AdminPointsWalletVO {

    /** 用户主键（users.id，对应积分钱包 user_id） */
    private String userId;

    /** 登录账号（已转小写） */
    private String account;

    /** 昵称 */
    private String nickName;

    /** 手机号；未绑定时可为 null 或空串 */
    private String phone;

    /** 账号状态：{@code active} 正常 / {@code disabled} 禁用 */
    private String status;

    /** 会员等级名称（如「普通会员」） */
    private String memberLevel;

    /** 积分余额，单位：积分；无钱包或余额为空时为 0 */
    private Integer pointsBalance;

    /** 积分钱包是否已创建（true=已有钱包记录，false=尚未建钱包、余额按 0 展示） */
    private Boolean walletExists;

    /** 钱包最近更新时间；{@code walletExists=false} 时为 null */
    private LocalDateTime walletUpdatedAt;

    /** 用户注册时间 */
    private LocalDateTime createdAt;
}
