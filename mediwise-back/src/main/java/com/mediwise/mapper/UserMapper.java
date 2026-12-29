package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.User;
import org.apache.ibatis.annotations.Mapper;

/**
 * App 用户表 Mapper，对应表 {@code users}。
 * <p>主键格式为 {@code app_<账号>}（非自增，业务生成），登录名 {@code account} 有小写唯一索引；
 * 登录查询与注册落库均通过本接口完成。本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，
 * 删除为物理删除（不级联清理药箱、订单等关联数据）。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Mapper
public interface UserMapper extends BaseMapper<User> {
}
