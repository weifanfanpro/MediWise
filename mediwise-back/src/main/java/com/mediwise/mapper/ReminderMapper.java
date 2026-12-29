package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.Reminder;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用药提醒计划 Mapper，对应表 {@code reminders}。
 * <p>同一计划分组（{@code planId}）下按服药时间点存多条提醒，记录单次剂量、重复模式（{@code everyday}/{@code weekday}/{@code custom}）、
 * 餐时与归属用户 {@code ownerUserId}。本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，
 * 删除为物理删除；删除提醒时需由调用方同步清理关联打卡日志。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface ReminderMapper extends BaseMapper<Reminder> {
}
