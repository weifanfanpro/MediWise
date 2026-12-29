package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.AdminAccount;
import org.apache.ibatis.annotations.Mapper;

/**
 * 管理端账号 Mapper，对应表 {@code admin_accounts}。
 * <p>存储管理员用户名、SHA-256 密码哈希、角色（{@code super_admin}/{@code operator}/{@code cs}/{@code tech}/{@code finance}）
 * 与状态（{@code enabled}/{@code disabled}）。本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface AdminAccountMapper extends BaseMapper<AdminAccount> {
}
