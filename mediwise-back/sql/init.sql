-- ============================================================
-- MediWise 智药助理 数据库初始化脚本
-- 数据库：mediwise    字符集：utf8mb4
-- MySQL 5.7+ / 8.0+
--
-- 执行方式（任选其一）：
--   1) Navicat / DBeaver 中连接后，直接运行整个文件
--   2) 命令行： mysql -h <host> -uroot -p < init.sql
--
-- 本脚本幂等：全部使用 CREATE TABLE IF NOT EXISTS，
-- 可重复执行，不会删除已有数据。
-- ============================================================

CREATE DATABASE IF NOT EXISTS `mediwise`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_general_ci;

USE `mediwise`;


-- ============================================================
-- 一、用户与账号
-- ============================================================

-- 用户表（App 账号密码用户）
-- 主键策略 INPUT：app_<账号>
CREATE TABLE IF NOT EXISTS `users` (
  `id`            VARCHAR(64)  NOT NULL COMMENT '主键：app_<账号>',
  `nick_name`     VARCHAR(64)  DEFAULT NULL COMMENT '昵称',
  `avatar_url`    VARCHAR(500) DEFAULT '' COMMENT '头像地址',
  `account`       VARCHAR(64)  DEFAULT NULL COMMENT 'App 登录账号',
  `password_hash` VARCHAR(255) DEFAULT NULL COMMENT 'PBKDF2 密码哈希',
  `phone`         VARCHAR(20)  DEFAULT '' COMMENT '手机号',
  `email`         VARCHAR(100) DEFAULT '' COMMENT '邮箱',
  `gender`        TINYINT      DEFAULT 0 COMMENT '性别：0未知 1男 2女',
  `status`        VARCHAR(10)  DEFAULT 'active' COMMENT '账号状态：active / disabled',
  `member_level`  VARCHAR(20)  DEFAULT '普通会员' COMMENT '会员等级',
  `created_at`    DATETIME     DEFAULT NULL,
  `updated_at`    DATETIME     DEFAULT NULL,
  `last_login_at` DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_users_account` (`account`),
  KEY `idx_users_phone` (`phone`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

-- 用户积分钱包（主键 INPUT：等于用户 id）
CREATE TABLE IF NOT EXISTS `user_points_wallet` (
  `user_id`         VARCHAR(64) NOT NULL COMMENT '用户 id',
  `points_balance` INT         DEFAULT 0 COMMENT '积分余额',
  `created_at`     DATETIME    DEFAULT NULL,
  `updated_at`     DATETIME    DEFAULT NULL,
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户积分钱包';

-- 积分流水
CREATE TABLE IF NOT EXISTS `user_points_logs` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT,
  `user_id`     VARCHAR(64)  NOT NULL COMMENT '用户 id',
  `type`       VARCHAR(20)  DEFAULT NULL COMMENT '类型：earn / spend',
  `delta`      INT          DEFAULT 0 COMMENT '变动值，正为加、负为减',
  `source`     VARCHAR(50)  DEFAULT NULL COMMENT '来源标识',
  `ref_id`     VARCHAR(64)  DEFAULT NULL COMMENT '关联业务 id',
  `reason`     VARCHAR(200) DEFAULT NULL COMMENT '原因：takeMedicine / newUser 等',
  `created_at` DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_pl_user` (`user_id`),
  KEY `idx_pl_created` (`created_at`),
  KEY `idx_pl_source_ref` (`user_id`, `source`, `ref_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='积分流水';

-- 收货地址
CREATE TABLE IF NOT EXISTS `user_shipping_addresses` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT,
  `address_id` VARCHAR(64)  NOT NULL COMMENT '业务地址 id',
  `user_id`     VARCHAR(64)  NOT NULL COMMENT '用户 id',
  `receiver`   VARCHAR(50)  DEFAULT NULL COMMENT '收货人',
  `phone`      VARCHAR(20)  DEFAULT NULL COMMENT '手机号',
  `region`     VARCHAR(200) DEFAULT NULL COMMENT '省市区',
  `detail`     VARCHAR(500) DEFAULT NULL COMMENT '详细地址',
  `tag`        VARCHAR(20)  DEFAULT NULL COMMENT '标签：家/公司',
  `is_default` TINYINT(1)   DEFAULT 0 COMMENT '是否默认地址',
  `created_at` DATETIME     DEFAULT NULL,
  `updated_at` DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_addr_id` (`address_id`),
  KEY `idx_addr_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='收货地址';

-- 用户反馈
CREATE TABLE IF NOT EXISTS `user_feedbacks` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT,
  `user_id`          VARCHAR(64)  DEFAULT NULL COMMENT '用户 id',
  `nick_name`       VARCHAR(64)  DEFAULT NULL COMMENT '昵称快照',
  `avatar_url`      VARCHAR(500) DEFAULT '' COMMENT '头像快照',
  `type`            VARCHAR(20)  DEFAULT '其他' COMMENT '类型：功能建议/BUG反馈/体验优化/咨询求助/投诉建议/其他',
  `priority`        VARCHAR(10)  DEFAULT '中' COMMENT '优先级：低/中/高/紧急',
  `content`         TEXT         COMMENT '反馈内容',
  `images`          JSON         DEFAULT NULL COMMENT '截图 URL 数组',
  `status`          VARCHAR(20)  DEFAULT '待处理' COMMENT '状态：待处理/处理中/已回复/已关闭',
  `reply`           VARCHAR(600) DEFAULT '' COMMENT '管理员回复',
  `replied_by`      VARCHAR(50)  DEFAULT '' COMMENT '回复人',
  `replied_at`      DATETIME     DEFAULT NULL COMMENT '回复时间',
  `date`            VARCHAR(20)  DEFAULT NULL COMMENT '提交日期 yyyy-MM-dd',
  `created_at`      DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_fb_user` (`user_id`),
  KEY `idx_fb_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户反馈';


-- ============================================================
-- 二、药品与药箱
-- ============================================================

-- 药品识别记录（拍照/扫码识别后写入）
CREATE TABLE IF NOT EXISTS `medicines` (
  `id`                   BIGINT       NOT NULL AUTO_INCREMENT,
  `trade_name`           VARCHAR(200) NOT NULL COMMENT '药品商品名称',
  `generic_name`         VARCHAR(200) DEFAULT NULL COMMENT '药品通用名称',
  `indication`           TEXT         COMMENT '适应症',
  `dosage_summary`       TEXT         COMMENT '用法用量摘要',
  `is_quantifiable`      TINYINT(1)   DEFAULT 0 COMMENT '是否可计量余量',
  `dose_text`            VARCHAR(200) DEFAULT NULL COMMENT '单次用量描述',
  `total_amount_text`    VARCHAR(100) DEFAULT NULL COMMENT '总余量描述，如 24粒',
  `usage_method`         VARCHAR(50)  DEFAULT NULL COMMENT '给药方式：oral/topical/eye 等',
  `daily_frequency`      INT          DEFAULT NULL COMMENT '每日次数',
  `meal_timing`          VARCHAR(20)  DEFAULT NULL COMMENT '餐时：none/before/after/empty',
  `suggested_slots`      VARCHAR(200) DEFAULT NULL COMMENT '建议时段',
  `warnings`             TEXT         COMMENT '注意事项',
  `contraindications`    TEXT         COMMENT '禁忌',
  `manufacturer`         VARCHAR(200) DEFAULT NULL COMMENT '生产单位',
  `approval_number`      VARCHAR(100) DEFAULT NULL COMMENT '批准文号',
  `category`             VARCHAR(50)  DEFAULT NULL COMMENT '分类（批准文号字母推断）',
  `is_national_drug`     TINYINT(1)   DEFAULT NULL COMMENT '是否国药（批准文号推断）',
  `production_batch`     VARCHAR(100) DEFAULT NULL COMMENT '生产批号',
  `production_date`      DATE         DEFAULT NULL COMMENT '生产日期',
  `expiry_date`          DATE         DEFAULT NULL COMMENT '有效期至（可由生产日期+保质期计算）',
  `last_scan_at`         DATETIME     DEFAULT NULL COMMENT '最近识别时间',
  `created_at`           DATETIME     DEFAULT NULL,
  `updated_at`           DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_med_trade_name` (`trade_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='药品识别记录';

-- 药品库（搜索/导入用）
CREATE TABLE IF NOT EXISTS `medicine_library` (
  `id`                BIGINT       NOT NULL AUTO_INCREMENT,
  `trade_name`        VARCHAR(200) NOT NULL COMMENT '药品商品名称',
  `generic_name`      VARCHAR(200) DEFAULT '' COMMENT '药品通用名称',
  `approval_number`   VARCHAR(50)  DEFAULT '' COMMENT '批准文号',
  `manufacturer`      VARCHAR(200) DEFAULT '' COMMENT '生产单位',
  `indication`        TEXT         COMMENT '适应症',
  `dosage_summary`    TEXT         COMMENT '用法用量摘要',
  `daily_frequency`   INT          DEFAULT NULL COMMENT '每日次数',
  `dose_text`         VARCHAR(200) DEFAULT NULL COMMENT '单次用量描述',
  `total_amount_text` VARCHAR(100) DEFAULT NULL COMMENT '药品总量描述，如 24粒',
  `usage_method`      VARCHAR(50)  DEFAULT NULL COMMENT '用药方式：oral/topical/eye 等',
  `is_quantifiable`   TINYINT(1)   DEFAULT 0 COMMENT '能否量化余量',
  `meal_timing`       VARCHAR(20)  DEFAULT NULL COMMENT '餐时：none/before/after/empty',
  `suggested_slots`   VARCHAR(200) DEFAULT NULL COMMENT '建议使用时段',
  `warnings`          TEXT         COMMENT '注意事项',
  `contraindications` TEXT         COMMENT '禁忌',
  `category`          VARCHAR(50)  DEFAULT '' COMMENT '分类：批准文号字母类别（化学药品/中成药等）',
  `is_national_drug`  TINYINT(1)   DEFAULT 0 COMMENT '是否国药（国药准字）',
  `image_url`         VARCHAR(512) DEFAULT NULL COMMENT '药品图片 URL（MinIO）',
  `status`            VARCHAR(10)  DEFAULT 'not_in_kb' COMMENT '历史向量库同步标记（已废弃，仅保留兼容）：in_kb / not_in_kb',
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_lib_trade_name` (`trade_name`),
  KEY `idx_lib_generic_name` (`generic_name`),
  KEY `idx_lib_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='药品库';

-- 我的药箱
CREATE TABLE IF NOT EXISTS `user_medicines` (
  `id`                BIGINT       NOT NULL AUTO_INCREMENT,
  `owner_user_id`      VARCHAR(64)  NOT NULL COMMENT '归属用户 id',
  `actor_user_id`      VARCHAR(64)  DEFAULT NULL COMMENT '操作人 id（家人待办时为家人）',
  `medicine_id`       BIGINT       DEFAULT NULL COMMENT '关联 medicines.id',
  `name`              VARCHAR(200) NOT NULL COMMENT '药品名称',
  `rule`              VARCHAR(500) DEFAULT NULL COMMENT '用药规则摘要',
  `is_quantifiable`   TINYINT(1)   DEFAULT 0 COMMENT '是否记录余量',
  `dose_text`         VARCHAR(200) DEFAULT NULL COMMENT '单次用量',
  `total_amount_text` VARCHAR(100) DEFAULT NULL COMMENT '剩余数量，如 24粒',
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_um_owner_user` (`owner_user_id`),
  KEY `idx_um_medicine` (`medicine_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='我的药箱';


-- ============================================================
-- 三、提醒与打卡
-- ============================================================

-- 用药提醒
CREATE TABLE IF NOT EXISTS `reminders` (
  `id`               BIGINT       NOT NULL AUTO_INCREMENT,
  `owner_user_id`     VARCHAR(64)  NOT NULL COMMENT '归属用户 id',
  `actor_user_id`     VARCHAR(64)  DEFAULT NULL COMMENT '创建人 id',
  `user_medicine_id` BIGINT       DEFAULT NULL COMMENT '关联药箱 id',
  `medicine_name`    VARCHAR(200) DEFAULT NULL COMMENT '药品名称快照',
  `time`             VARCHAR(10)  NOT NULL COMMENT '提醒时间 HH:mm',
  `start_date`       VARCHAR(20)  DEFAULT NULL COMMENT '生效日期 yyyy-MM-dd',
  `dose_value`       VARCHAR(50)  DEFAULT NULL COMMENT '单次剂量数值',
  `dose_unit`        VARCHAR(20)  DEFAULT NULL COMMENT '剂量单位',
  `dose_text`        VARCHAR(200) DEFAULT NULL COMMENT '用量描述',
  `repeat_mode`      VARCHAR(20)  DEFAULT 'everyday' COMMENT '重复：everyday/weekday/custom',
  `custom_weekdays`  VARCHAR(100) DEFAULT NULL COMMENT '自定义星期 JSON 数组',
  `notify_ring`      TINYINT(1)   DEFAULT 0 COMMENT '是否响铃',
  `notify_vibrate`   TINYINT(1)   DEFAULT 1 COMMENT '是否震动',
  `daily_frequency`  INT          DEFAULT 1 COMMENT '每日次数',
  `meal_timing`      VARCHAR(20)  DEFAULT 'none' COMMENT '餐时',
  `plan_id`          VARCHAR(64)  DEFAULT NULL COMMENT '同一批次计划 id',
  `enabled`          TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否启用：1 启用 / 0 软停用（不删除历史打卡）',
  `updated_at`       DATETIME     DEFAULT NULL COMMENT '最近更新时间',
  `created_at`       DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_rem_owner_user` (`owner_user_id`),
  KEY `idx_rem_um` (`user_medicine_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用药提醒';

-- 服药打卡记录（事件流水独立于提醒计划生命周期，带快照与稳定槽位键）
CREATE TABLE IF NOT EXISTS `reminder_logs` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT,
  `reminder_id`    BIGINT       NOT NULL COMMENT '提醒 id（仅作来源引用，防重不依赖它）',
  `date`           VARCHAR(20)  NOT NULL COMMENT '日期 yyyy-MM-dd',
  `owner_user_id`  VARCHAR(64)  DEFAULT NULL COMMENT '归属用户 id',
  `actor_user_id`  VARCHAR(64)  DEFAULT NULL COMMENT '打卡人 id',
  `user_medicine_id` BIGINT     DEFAULT NULL COMMENT '药箱条目 id 快照',
  `medicine_name`  VARCHAR(200) DEFAULT NULL COMMENT '药品名称快照',
  `schedule_time`  VARCHAR(10)  DEFAULT NULL COMMENT '计划服药时刻快照 HH:mm',
  `dose_text`      VARCHAR(200) DEFAULT NULL COMMENT '单次剂量文案快照',
  `dose_value`     VARCHAR(50)  DEFAULT NULL COMMENT '单次剂量数值快照',
  `dose_unit`      VARCHAR(20)  DEFAULT NULL COMMENT '剂量单位快照',
  `slot_key`       VARCHAR(80)  DEFAULT NULL COMMENT '稳定槽位键：u{userMedicineId}_{HH:mm}',
  `taken_at`       DATETIME     DEFAULT NULL COMMENT '打卡时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_log_unique` (`reminder_id`, `date`, `owner_user_id`),
  UNIQUE KEY `uk_log_slot` (`owner_user_id`, `date`, `slot_key`),
  KEY `idx_log_owner_user_date` (`owner_user_id`, `date`),
  KEY `idx_log_um_date` (`user_medicine_id`, `date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='服药打卡记录';

-- 提醒推送记录表已随微信小程序下线删除（原 reminder_push_logs），见 remove-miniprogram-fields.sql

-- 每周漏服统计（主键 INPUT）
CREATE TABLE IF NOT EXISTS `weekly_missed_stats` (
  `id`           VARCHAR(64) NOT NULL COMMENT '主键',
  `owner_user_id` VARCHAR(64) DEFAULT NULL COMMENT '用户 id',
  `week_start`   VARCHAR(20) DEFAULT NULL COMMENT '周开始日期',
  `week_end`     VARCHAR(20) DEFAULT NULL COMMENT '周结束日期',
  `stats_total`  INT         DEFAULT 0 COMMENT '总应服次数',
  `stats_ok`     INT         DEFAULT 0 COMMENT '按时服用次数',
  `stats_missed` INT         DEFAULT 0 COMMENT '漏服次数',
  `stats_rate`   INT         DEFAULT 0 COMMENT '依从率百分比',
  `weekly_data`  TEXT        COMMENT '每日明细 JSON',
  `created_at`   DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_wms_owner_user` (`owner_user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='每周漏服统计';


-- ============================================================
-- 四、家庭关怀
-- ============================================================

CREATE TABLE IF NOT EXISTS `family_relations` (
  `id`            BIGINT      NOT NULL AUTO_INCREMENT,
  `owner_user_id`  VARCHAR(64) NOT NULL COMMENT '被照看方（家属本人）id',
  `member_user_id` VARCHAR(64) NOT NULL COMMENT '家人 id',
  `status`        VARCHAR(20) DEFAULT 'accepted' COMMENT '状态：accepted / pending',
  `created_at`    DATETIME    DEFAULT NULL,
  `updated_at`    DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_pair` (`owner_user_id`, `member_user_id`),
  KEY `idx_family_member_user` (`member_user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭成员关系';

CREATE TABLE IF NOT EXISTS `family_pending_medicines` (
  `id`                 BIGINT       NOT NULL AUTO_INCREMENT,
  `owner_user_id`       VARCHAR(64)  NOT NULL COMMENT '归属用户 id',
  `actor_user_id`       VARCHAR(64)  DEFAULT NULL COMMENT '代添加的家人 id',
  `name`               VARCHAR(200) NOT NULL COMMENT '药品名称',
  `rule`               VARCHAR(500) DEFAULT NULL COMMENT '用药规则',
  `is_quantifiable`    TINYINT(1)   DEFAULT 0 COMMENT '是否记录余量',
  `dose_text`          VARCHAR(200) DEFAULT NULL COMMENT '单次用量',
  `total_amount_text`  VARCHAR(100) DEFAULT NULL COMMENT '剩余数量',
  `draft_plan`         TEXT         COMMENT '提醒计划草稿 JSON',
  `status`             VARCHAR(20)  DEFAULT 'pending' COMMENT '状态：pending/activated/ignored',
  `activated_at`       DATETIME     DEFAULT NULL COMMENT '激活时间',
  `ignored_at`         DATETIME     DEFAULT NULL COMMENT '忽略时间',
  `activated_by`       VARCHAR(64)  DEFAULT NULL COMMENT '操作人 id',
  `user_medicine_id`   BIGINT       DEFAULT NULL COMMENT '激活后的药箱 id',
  `created_at`         DATETIME     DEFAULT NULL,
  `updated_at`         DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_fpm_owner_user` (`owner_user_id`),
  KEY `idx_fpm_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家人代添加待确认药品';


-- ============================================================
-- 五、积分商城
-- ============================================================

CREATE TABLE IF NOT EXISTS `mall_products` (
  `id`             BIGINT        NOT NULL AUTO_INCREMENT,
  `product_id`     VARCHAR(64)   NOT NULL COMMENT '业务商品 id',
  `name`           VARCHAR(200)  NOT NULL COMMENT '商品名称',
  `description`    TEXT          COMMENT '商品描述',
  `cover_url`      VARCHAR(500)  DEFAULT '' COMMENT '封面图',
  `points_price`   INT           DEFAULT 0 COMMENT '积分售价',
  `cash_price`     DECIMAL(10,2) DEFAULT 0.00 COMMENT '现金售价',
  `original_price` DECIMAL(10,2) DEFAULT 0.00 COMMENT '原价',
  `stock`          INT           DEFAULT 0 COMMENT '库存',
  `sales_count`    INT           DEFAULT 0 COMMENT '销量',
  `rating`         DECIMAL(2,1)  DEFAULT 5.0 COMMENT '评分',
  `category`       VARCHAR(50)   DEFAULT NULL COMMENT '分类',
  `status`         VARCHAR(10)   DEFAULT 'on' COMMENT '上架状态：on / off',
  `created_at`     DATETIME      DEFAULT NULL,
  `updated_at`     DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_product_id` (`product_id`),
  KEY `idx_product_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='积分商城商品';

CREATE TABLE IF NOT EXISTS `mall_orders` (
  `id`                   BIGINT      NOT NULL AUTO_INCREMENT,
  `order_id`             VARCHAR(64) NOT NULL COMMENT '业务订单号',
  `user_id`               VARCHAR(64) NOT NULL COMMENT '下单用户 id',
  `status`               VARCHAR(20) DEFAULT 'created' COMMENT '状态：created/paid/packing/shipping/delivered',
  `points_cost`          INT         DEFAULT 0 COMMENT '消耗积分',
  `points_balance_after` INT         DEFAULT NULL COMMENT '扣减后余额',
  `address_snapshot`     TEXT        COMMENT '收货地址快照 JSON',
  `status_timeline`      TEXT        COMMENT '状态时间线 JSON',
  `created_at`           DATETIME    DEFAULT NULL,
  `updated_at`           DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_id` (`order_id`),
  KEY `idx_order_user` (`user_id`),
  KEY `idx_order_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='积分商城订单';

CREATE TABLE IF NOT EXISTS `mall_order_items` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT,
  `order_id`     VARCHAR(64)  NOT NULL COMMENT '订单号',
  `product_id`   VARCHAR(64)  NOT NULL COMMENT '商品 id',
  `product_name` VARCHAR(200) DEFAULT NULL COMMENT '商品名称快照',
  `cover_url`    VARCHAR(500) DEFAULT '' COMMENT '封面快照',
  `points_price` INT          DEFAULT 0 COMMENT '积分单价',
  `quantity`     INT          DEFAULT 1 COMMENT '数量',
  PRIMARY KEY (`id`),
  KEY `idx_oi_order` (`order_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单明细';


-- ============================================================
-- 六、积分规则与配置
-- ============================================================

CREATE TABLE IF NOT EXISTS `points_rules` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT,
  `rule_key`     VARCHAR(64)  NOT NULL COMMENT '规则键',
  `rule_name`    VARCHAR(100) DEFAULT NULL COMMENT '规则名称',
  `points_value` INT          DEFAULT 0 COMMENT '积分值',
  `description`  VARCHAR(500) DEFAULT NULL COMMENT '说明',
  `enabled`      TINYINT(1)   DEFAULT 1 COMMENT '是否启用',
  `created_at`   DATETIME     DEFAULT NULL,
  `updated_at`   DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_rule_key` (`rule_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='积分规则';

CREATE TABLE IF NOT EXISTS `points_config` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT,
  `config_key`   VARCHAR(64)  NOT NULL COMMENT '配置键',
  `config_value` VARCHAR(500) DEFAULT NULL COMMENT '配置值',
  `description`  VARCHAR(500) DEFAULT NULL COMMENT '说明',
  `updated_at`   DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_config_key` (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='积分配置';


-- ============================================================
-- 七、AI 咨询
-- ============================================================

CREATE TABLE IF NOT EXISTS `ai_chat_sessions` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT,
  `user_id`     VARCHAR(64)  NOT NULL COMMENT '用户 id',
  `title`      VARCHAR(200) DEFAULT NULL COMMENT '会话标题',
  `messages`   MEDIUMTEXT   COMMENT '消息列表 JSON',
  `created_at` DATETIME     DEFAULT NULL,
  `updated_at` DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_aic_user` (`user_id`),
  KEY `idx_aic_updated` (`updated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 咨询会话';


-- ============================================================
-- 八、管理后台
-- ============================================================

CREATE TABLE IF NOT EXISTS `admin_accounts` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT,
  `username`      VARCHAR(64)  NOT NULL COMMENT '登录名',
  `display_name`  VARCHAR(50)  DEFAULT '' COMMENT '显示名称',
  `password_hash` VARCHAR(255) NOT NULL COMMENT 'SHA-256 密码哈希',
  `email`         VARCHAR(100) DEFAULT '' COMMENT '邮箱',
  `phone`         VARCHAR(20)  DEFAULT '' COMMENT '手机号',
  `role`          VARCHAR(30)  DEFAULT 'operator' COMMENT '角色：super_admin / operator',
  `permissions`   JSON         DEFAULT NULL COMMENT '权限列表',
  `status`        VARCHAR(10)  DEFAULT 'enabled' COMMENT '状态：enabled / disabled',
  `created_by`    VARCHAR(64)  DEFAULT '' COMMENT '创建人',
  `created_at`    DATETIME     DEFAULT NULL,
  `updated_at`    DATETIME     DEFAULT NULL,
  `last_login_at` DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_admin_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理员账号';

CREATE TABLE IF NOT EXISTS `admin_sessions` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT,
  `username`   VARCHAR(64) NOT NULL COMMENT '管理员登录名',
  `token`      VARCHAR(128) NOT NULL COMMENT '会话 token',
  `ip`         VARCHAR(50) DEFAULT '' COMMENT '登录 IP',
  `expires_at` BIGINT      DEFAULT NULL COMMENT '过期时间戳（毫秒）',
  `created_at` DATETIME    DEFAULT NULL,
  `updated_at` DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_session_token` (`token`),
  KEY `idx_session_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理员会话';

CREATE TABLE IF NOT EXISTS `admin_operation_logs` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT,
  `username`    VARCHAR(64)  DEFAULT NULL COMMENT '操作人',
  `action`      VARCHAR(100) DEFAULT NULL COMMENT '操作类型',
  `target_type` VARCHAR(50)  DEFAULT NULL COMMENT '对象类型',
  `target_id`   VARCHAR(64)  DEFAULT NULL COMMENT '对象 id',
  `detail`      TEXT         COMMENT '详情',
  `ip`          VARCHAR(50)  DEFAULT NULL COMMENT '来源 IP',
  `created_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_aol_username` (`username`),
  KEY `idx_aol_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理员操作日志';


-- ============================================================
-- 九、依尼 AI 工作流
-- ============================================================

-- 会话消息（模型上下文）
CREATE TABLE IF NOT EXISTS `conversation_messages` (
  `id`         BIGINT PRIMARY KEY AUTO_INCREMENT,
  `session_id` BIGINT       NOT NULL,
  `role`       VARCHAR(16)  NOT NULL,
  `content`    LONGTEXT     NOT NULL,
  `seq`        INT          NOT NULL,
  `status`     VARCHAR(16)  NOT NULL DEFAULT 'COMPLETE' COMMENT '消息状态：COMPLETE 正常 / INTERRUPTED 中断 / FAILED 失败',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_session_seq` (`session_id`, `seq`),
  KEY `idx_session_seq` (`session_id`, `seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会话消息（模型上下文）';

-- 消息 UI 交互扩展（drug_card / quick_reply）
CREATE TABLE IF NOT EXISTS `message_interactions` (
  `id`           BIGINT PRIMARY KEY AUTO_INCREMENT,
  `message_id`   BIGINT       NULL,
  `session_id`   BIGINT       NOT NULL,
  `type`         VARCHAR(32)  NOT NULL COMMENT 'drug_card/quick_reply',
  `payload_json` LONGTEXT     NOT NULL,
  `created_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY `idx_session` (`session_id`),
  KEY `idx_message` (`message_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消息 UI 交互扩展';

-- 工作流上下文（可选：配置 mediwise.agent.workflow.state-store=db 时使用，默认走 Redis）
CREATE TABLE IF NOT EXISTS `ai_workflow_states` (
  `id`             BIGINT PRIMARY KEY AUTO_INCREMENT,
  `session_id`     BIGINT      NOT NULL COMMENT 'AI 会话 id',
  `scene`          VARCHAR(32) NOT NULL COMMENT '板块场景：drug/health/reminder',
  `state_json`     TEXT        NOT NULL COMMENT '工作流状态 JSON',
  `version`        INT         NOT NULL DEFAULT 1 COMMENT '状态版本',
  `expire_at`      DATETIME    NOT NULL COMMENT '状态过期时间',
  `expire_reason`  VARCHAR(64) NULL COMMENT '过期原因',
  `updated_by`     VARCHAR(64) NULL COMMENT '更新人/处理器',
  `context_json`   LONGTEXT    NULL COMMENT '强类型上下文 JSON',
  `created_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_session_scene` (`session_id`, `scene`),
  KEY `idx_expire_at` (`expire_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='依尼工作流上下文';

-- 药品名结构化检索索引
CREATE TABLE IF NOT EXISTS `medicine_name_index` (
  `id`              BIGINT PRIMARY KEY AUTO_INCREMENT,
  `library_id`      BIGINT       NOT NULL,
  `name`            VARCHAR(255) NOT NULL,
  `name_type`       VARCHAR(16)  NOT NULL COMMENT 'trade/generic/variant',
  `normalized_name` VARCHAR(255) NOT NULL,
  `tokens`          TEXT         NOT NULL COMMENT '2-4 gram token',
  `pinyin`          VARCHAR(255) NULL,
  `pinyin_initials` VARCHAR(128) NULL,
  `updated_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY `idx_library` (`library_id`),
  KEY `idx_normalized` (`normalized_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='药品名结构化检索索引';

-- 工作流埋点事件
CREATE TABLE IF NOT EXISTS `ai_workflow_traces` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `user_id`     VARCHAR(64)  NULL,
  `session_id`  BIGINT       NULL,
  `intent`      VARCHAR(32)  NULL COMMENT 'DRUG_CONSULT/HEALTH_QA/REMINDER_SETUP/CHITCHAT',
  `event_type`  VARCHAR(32)  NOT NULL COMMENT 'INTENT/DRUG_CANDIDATES/DRUG_CONFIRM/GUIDE_STEP/REMINDER_PROPOSED/REMINDER_CONFIRMED/TOOL_CALL',
  `event_value` VARCHAR(255) NULL,
  `detail`      TEXT         NULL,
  `duration_ms` BIGINT       NULL,
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY `idx_created_at` (`created_at`),
  KEY `idx_intent_event` (`intent`, `event_type`),
  KEY `idx_session` (`session_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='依尼工作流埋点';

-- AI 消息用户反馈
CREATE TABLE IF NOT EXISTS `ai_message_feedback` (
  `id`         BIGINT PRIMARY KEY AUTO_INCREMENT,
  `message_id` BIGINT       NULL,
  `session_id` BIGINT       NULL,
  `user_id`    VARCHAR(64)  NULL,
  `vote`       INT          NOT NULL COMMENT '1 赞 / -1 踩',
  `reason`     VARCHAR(500) NULL,
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY `idx_created_at` (`created_at`),
  KEY `idx_message` (`message_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 消息用户反馈';


-- ============================================================
-- 十、初始数据
-- ============================================================

-- 积分规则
INSERT INTO `points_rules` (`rule_key`, `rule_name`, `points_value`, `description`, `enabled`, `created_at`, `updated_at`)
VALUES
  ('takeMedicine', '服药打卡', 1, '每次完成服药打卡获得积分', 1, NOW(), NOW()),
  ('newUser', '新人注册', 1000, '新用户首次登录赠送积分', 1, NOW(), NOW())
ON DUPLICATE KEY UPDATE `rule_name` = VALUES(`rule_name`),
                        `points_value` = VALUES(`points_value`);

-- 积分配置
INSERT INTO `points_config` (`config_key`, `config_value`, `description`, `updated_at`)
VALUES
  ('newUserPoints', '1000', '新用户初始积分', NOW()),
  ('takeMedicinePoints', '1', '每次打卡积分', NOW()),
  ('lowStockThresholdDays', '3', '余量预警天数', NOW())
ON DUPLICATE KEY UPDATE `config_value` = VALUES(`config_value`);

-- 默认管理员：账号 admin / 密码 admin123（SHA-256）
-- 上线后请立即修改密码，或删除该账号后调用 /api/admin/auth/bootstrap 重建
INSERT INTO `admin_accounts`
  (`username`, `display_name`, `password_hash`, `role`, `status`, `created_at`, `updated_at`)
SELECT 'admin', '超级管理员',
       SHA2('admin123', 256),
       'super_admin', 'enabled', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM `admin_accounts` WHERE `username` = 'admin');


-- ============================================================
-- 完成
-- 表数量：29 张
-- ============================================================
