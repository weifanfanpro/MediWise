package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.UserPointsWallet;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户积分钱包 Mapper，注册时用于初始化钱包。
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Mapper
public interface UserPointsWalletMapper extends BaseMapper<UserPointsWallet> {
}
