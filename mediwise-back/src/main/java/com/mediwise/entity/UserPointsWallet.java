package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户积分钱包，对应表 {@code user_points_wallet}。
 * <p>注册时随用户一起创建；若历史用户无钱包，查询钱包时会按 1000 初始积分懒建。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("user_points_wallet")
public class UserPointsWallet {

    /** 钱包主键即用户 id（IdType.INPUT，等于 users.id），与用户一对一 */
    @TableId(type = IdType.INPUT)
    private String userId;

    /** 当前可用积分余额（单位：积分）；注册/懒建初始 1000，数据库默认 0，扣减前校验余额充足 */
    private Integer pointsBalance;

    /** 钱包创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 余额最近变动时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss），加减积分时刷新 */
    private LocalDateTime updatedAt;
}
