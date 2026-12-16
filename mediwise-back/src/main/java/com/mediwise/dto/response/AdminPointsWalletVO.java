package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理端积分列表行：用户信息 + 钱包余额。
 *
 * @author mediwise
 * @date 2026/12/16
 */
@Data
@Builder
public class AdminPointsWalletVO {

    /** 用户主键（钱包主键同值） */
    private String userId;

    /** 登录账号 */
    private String account;

    /** 昵称 */
    private String nickName;

    /** 手机号 */
    private String phone;

    /** 账号状态 */
    private String status;

    /** 会员等级 */
    private String memberLevel;

    /** 积分余额；无钱包时为 0 */
    private Integer pointsBalance;

    /** 钱包是否已创建 */
    private Boolean walletExists;

    /** 钱包更新时间 */
    private LocalDateTime walletUpdatedAt;

    /** 用户注册时间 */
    private LocalDateTime createdAt;
}
