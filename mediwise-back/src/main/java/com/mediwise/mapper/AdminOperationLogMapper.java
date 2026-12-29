package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.AdminOperationLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 管理端操作审计日志 Mapper，对应表 {@code admin_operation_logs}（预留，当前业务尚未统一写入）。
 * <p>本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供；主键自增，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface AdminOperationLogMapper extends BaseMapper<AdminOperationLog> {
}
