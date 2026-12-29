package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.AdminSession;
import org.apache.ibatis.annotations.Mapper;

/**
 * 管理端登录会话 Mapper，对应表 {@code admin_sessions}。
 * <p>持久化管理端 token 及过期时间戳，与 Redis {@code admin:session:} 前缀键配合（有效期均为 8 小时）；
 * token 实际有效性校验以 Redis 为准。本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface AdminSessionMapper extends BaseMapper<AdminSession> {
}
