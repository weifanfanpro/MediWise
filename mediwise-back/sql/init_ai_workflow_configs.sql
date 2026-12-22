CREATE TABLE IF NOT EXISTS ai_workflow_configs (
    flow_key VARCHAR(32) NOT NULL COMMENT '快照类型：draft/published',
    config_json LONGTEXT NOT NULL COMMENT '节点配置与画布坐标 JSON',
    version INT NOT NULL DEFAULT 0 COMMENT '已发布版本号',
    updated_by VARCHAR(64) DEFAULT NULL COMMENT '最近操作管理员',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (flow_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 工作流草稿与发布配置';
