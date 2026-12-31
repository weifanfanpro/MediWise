-- ============================================================
-- 用药提醒链路解耦升级脚本（兼容 MySQL 5.7 / 8.0，可重复幂等执行）
-- 目标：
--   1) reminders 增加软停用标记 enabled 与 updated_at，不再随计划修改删历史；
--   2) reminder_logs 增加药品/时刻/剂量快照与稳定槽位键 slot_key，独立于 reminders 行生命周期；
--   3) 新增槽位级防重唯一索引 uk_log_slot(owner_user_id, date, slot_key)，替代对自增 reminder_id 的依赖；
--   4) user_points_logs 增加 (user_id, source, ref_id) 普通索引，支撑打卡积分幂等查询。
-- 注意：MySQL 5.7 不支持 ADD COLUMN IF NOT EXISTS，统一通过存储过程查 information_schema 后执行 DDL。
-- ============================================================

USE `mediwise`;

DROP PROCEDURE IF EXISTS `_mw_add_column_if_missing`;
DELIMITER $$
CREATE PROCEDURE `_mw_add_column_if_missing`(
    IN p_table VARCHAR(64),
    IN p_column VARCHAR(64),
    IN p_ddl TEXT
)
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = p_table AND COLUMN_NAME = p_column
    ) THEN
        SET @sql = CONCAT('ALTER TABLE `', p_table, '` ADD COLUMN ', p_ddl);
        PREPARE stmt FROM @sql;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$
DELIMITER ;

DROP PROCEDURE IF EXISTS `_mw_add_index_if_missing`;
DELIMITER $$
CREATE PROCEDURE `_mw_add_index_if_missing`(
    IN p_table VARCHAR(64),
    IN p_index VARCHAR(64),
    IN p_ddl TEXT
)
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = p_table AND INDEX_NAME = p_index
    ) THEN
        SET @sql = CONCAT('ALTER TABLE `', p_table, '` ADD ', p_ddl);
        PREPARE stmt FROM @sql;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$
DELIMITER ;

-- 1. reminders：软启用开关与更新时间
CALL `_mw_add_column_if_missing`('reminders', 'enabled',
    '`enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT ''是否启用：1 启用 / 0 已停用或取消（软删除保留引用）''');
CALL `_mw_add_column_if_missing`('reminders', 'updated_at',
    '`updated_at` DATETIME DEFAULT NULL COMMENT ''最近更新时间''');

UPDATE `reminders` SET `enabled` = 1 WHERE `enabled` IS NULL;

-- 2. reminder_logs：事件快照与稳定槽位键（参照 FHIR MedicationAdministration 独立于计划的记录思路）
CALL `_mw_add_column_if_missing`('reminder_logs', 'user_medicine_id',
    '`user_medicine_id` BIGINT DEFAULT NULL COMMENT ''药箱条目 id 快照''');
CALL `_mw_add_column_if_missing`('reminder_logs', 'medicine_name',
    '`medicine_name` VARCHAR(200) DEFAULT NULL COMMENT ''药品名称快照（不随提醒删除而丢失）''');
CALL `_mw_add_column_if_missing`('reminder_logs', 'schedule_time',
    '`schedule_time` VARCHAR(10) DEFAULT NULL COMMENT ''计划服药时刻快照 HH:mm''');
CALL `_mw_add_column_if_missing`('reminder_logs', 'dose_text',
    '`dose_text` VARCHAR(200) DEFAULT NULL COMMENT ''单次剂量文案快照''');
CALL `_mw_add_column_if_missing`('reminder_logs', 'dose_value',
    '`dose_value` VARCHAR(50) DEFAULT NULL COMMENT ''单次剂量数值快照''');
CALL `_mw_add_column_if_missing`('reminder_logs', 'dose_unit',
    '`dose_unit` VARCHAR(20) DEFAULT NULL COMMENT ''剂量单位快照''');
CALL `_mw_add_column_if_missing`('reminder_logs', 'slot_key',
    '`slot_key` VARCHAR(80) DEFAULT NULL COMMENT ''稳定槽位键：u{userMedicineId}_{HH:mm}，用于跨改期打卡防重''');

-- 回填存量快照（仅补空字段，不覆盖已有值）
UPDATE `reminder_logs` l
LEFT JOIN `reminders` r ON r.`id` = l.`reminder_id`
SET l.`user_medicine_id` = COALESCE(l.`user_medicine_id`, r.`user_medicine_id`),
    l.`medicine_name`   = COALESCE(l.`medicine_name`, r.`medicine_name`),
    l.`schedule_time`   = COALESCE(l.`schedule_time`, r.`time`),
    l.`dose_text`       = COALESCE(l.`dose_text`, r.`dose_text`),
    l.`dose_value`      = COALESCE(l.`dose_value`, r.`dose_value`),
    l.`dose_unit`       = COALESCE(l.`dose_unit`, r.`dose_unit`)
WHERE l.`schedule_time` IS NULL OR l.`medicine_name` IS NULL;

-- 回填 slot_key：有药箱 id 用 u{id}_HH:mm，缺药箱 id 的极老数据回退 r{reminderId}_HH:mm
UPDATE `reminder_logs`
SET `slot_key` = CONCAT(COALESCE(CONCAT('u', `user_medicine_id`), CONCAT('r', `reminder_id`)), '_', COALESCE(`schedule_time`, ''))
WHERE `slot_key` IS NULL;

-- 防重保护：若历史已存在同 (owner_user_id, date, slot_key) 多行，仅保留最小 id 行的槽位键，其余置 NULL（不删除任何历史打卡数据；MySQL 唯一索引允许多个 NULL）
UPDATE `reminder_logs` l
JOIN (
    SELECT `owner_user_id`, `date`, `slot_key`, MIN(`id`) AS keep_id
    FROM `reminder_logs`
    WHERE `slot_key` IS NOT NULL AND `owner_user_id` IS NOT NULL
    GROUP BY `owner_user_id`, `date`, `slot_key`
    HAVING COUNT(*) > 1
) dup ON l.`owner_user_id` = dup.`owner_user_id` AND l.`date` = dup.`date` AND l.`slot_key` = dup.`slot_key`
SET l.`slot_key` = NULL
WHERE l.`id` <> dup.`keep_id`;

CALL `_mw_add_index_if_missing`('reminder_logs', 'uk_log_slot',
    'UNIQUE INDEX `uk_log_slot` (`owner_user_id`, `date`, `slot_key`)');
CALL `_mw_add_index_if_missing`('reminder_logs', 'idx_log_um_date',
    'INDEX `idx_log_um_date` (`user_medicine_id`, `date`)');

-- 3. user_points_logs：打卡积分 ref_id 查重索引（普通索引避免影响其他来源同 refId 语义）
CALL `_mw_add_index_if_missing`('user_points_logs', 'idx_pl_source_ref',
    'INDEX `idx_pl_source_ref` (`user_id`, `source`, `ref_id`)');

DROP PROCEDURE IF EXISTS `_mw_add_column_if_missing`;
DROP PROCEDURE IF EXISTS `_mw_add_index_if_missing`;
