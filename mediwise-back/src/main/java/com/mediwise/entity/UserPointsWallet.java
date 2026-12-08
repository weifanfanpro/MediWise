package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户积分钱包，对应表 {@code user_points_wallet}。
 * <p>注册时随用户一起创建，主键与用户主键一致，便于按 userId 直接定位。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Data
@TableName("user_points_wallet")
public class UserPointsWallet {

    /** 钱包主键，等于对应用户的主键（userId） */
    @TableId(type = IdType.INPUT)
    private String userId;

    /** 积分余额，新用户初始值见 {@code AppConstants.NEW_USER_POINTS} */
    private Integer pointsBalance;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
