package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.UserPointsWallet;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户积分钱包 Mapper，对应表 {@code user_points_wallet}。
 * <p>主键为字符串 {@code userId}（与 users 主键一致，非自增），注册新用户时用于初始化钱包（初始赠送 1000 积分）。
 * 本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供；删除为物理删除，
 * 且积分更新在业务层采用读-改-写方式，非并发安全原子扣减。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Mapper
public interface UserPointsWalletMapper extends BaseMapper<UserPointsWallet> {
}
