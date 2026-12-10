package com.mediwise.mapper;

/**
 * admin_operation_logs 表数据访问（预留，暂未注入业务）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.AdminOperationLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AdminOperationLogMapper extends BaseMapper<AdminOperationLog> {
}
