package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.ReminderLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 服药打卡日志 Mapper，对应表 {@code reminder_logs}。
 * <p>按 {@code reminderId} + {@code date}（中国时区 yyyy-MM-dd）标识某提醒某日的打卡记录，并冗余 {@code ownerUserId} 便于按归属用户聚合统计。
 * 本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface ReminderLogMapper extends BaseMapper<ReminderLog> {
}
