package com.mediwise.mapper;

/**
 * admin_accounts 表数据访问。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.AdminAccount;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AdminAccountMapper extends BaseMapper<AdminAccount> {
}
