package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.User;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户表 Mapper，登录查询与注册落库均通过它完成。
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Mapper
public interface UserMapper extends BaseMapper<User> {
}
