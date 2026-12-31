-- ============================================================
-- 通用对话消息状态与序号唯一约束迁移（兼容 MySQL 5.7 / 8.0，可幂等重跑）
-- 1) conversation_messages 增加 status 字段（COMPLETE 正常 / INTERRUPTED 中断 / FAILED 失败）；
-- 2) 在无重复 (session_id, seq) 的前提下补充唯一索引 uk_session_seq，防止 seq 碰撞。
-- ============================================================

USE `mediwise`;

DROP PROCEDURE IF EXISTS `_mw_add_col_chat`;
DELIMITER $$
CREATE PROCEDURE `_mw_add_col_chat`(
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

CALL `_mw_add_col_chat`('conversation_messages', 'status',
    '`status` VARCHAR(16) NOT NULL DEFAULT ''COMPLETE'' COMMENT ''消息状态：COMPLETE 正常 / INTERRUPTED 中断 / FAILED 失败''');

UPDATE `conversation_messages` SET `status` = 'COMPLETE' WHERE `status` IS NULL;

DROP PROCEDURE IF EXISTS `_mw_add_col_chat`;

-- 仅当不存在重复 (session_id, seq) 时才添加唯一索引；使用动态 PREPARE 兼容 MySQL 5.7 存储过程限制
SET @dup_groups := (
    SELECT COUNT(*) FROM (
        SELECT session_id, seq FROM conversation_messages
        GROUP BY session_id, seq HAVING COUNT(*) > 1
    ) d
);

DROP PROCEDURE IF EXISTS `_mw_add_uk_session_seq`;
DELIMITER $$
CREATE PROCEDURE `_mw_add_uk_session_seq`(IN p_dup_cnt INT)
BEGIN
    IF p_dup_cnt = 0 AND NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'conversation_messages' AND INDEX_NAME = 'uk_session_seq'
    ) THEN
        PREPARE stmt FROM 'ALTER TABLE `conversation_messages` ADD UNIQUE INDEX `uk_session_seq` (`session_id`, `seq`)';
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$
DELIMITER ;

CALL `_mw_add_uk_session_seq`(@dup_groups);
DROP PROCEDURE IF EXISTS `_mw_add_uk_session_seq`;
