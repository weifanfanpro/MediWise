package com.mediwise.mapper;

/**
 * admin_sessions 表数据访问。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.AdminSession;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AdminSessionMapper extends BaseMapper<AdminSession> {
}
