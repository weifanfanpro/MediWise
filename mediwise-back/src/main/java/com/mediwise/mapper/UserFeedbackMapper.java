package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.UserFeedback;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户意见反馈 Mapper，对应表 {@code user_feedbacks}。
 * <p>保存反馈正文及提交时的昵称、头像快照，处理状态/优先级/类型依赖数据库默认值。
 * 本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供；主键自增，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface UserFeedbackMapper extends BaseMapper<UserFeedback> {
}
