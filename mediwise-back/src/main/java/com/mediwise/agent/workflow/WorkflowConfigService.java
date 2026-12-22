package com.mediwise.agent.workflow;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 工作流配置只读约束：运行时参数与提示词以 Nacos 绑定结果为准，不再用库内快照覆盖。
 *
 * @author mediwise
 * @date 2026/12/22
 */
@Slf4j
@Service
public class WorkflowConfigService {

    /**
     * 启动时明确跳过历史草稿/发布快照，避免管理端旧数据盖住 Nacos 配置。
     */
    @PostConstruct
    public void restorePublished() {
        log.info("工作流预览只读，运行时配置以 Nacos 为准，不加载 ai_workflow_configs");
    }
}
