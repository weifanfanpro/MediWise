package com.mediwise;

import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.config.AgentProperties;
import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.config.AiProperties;
import com.mediwise.config.MapProperties;
import com.mediwise.config.ReminderProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * MediWise 后端 Spring Boot 启动入口：扫描 Mapper、启用定时任务与业务配置属性绑定。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@SpringBootApplication
@MapperScan("com.mediwise.mapper")
@EnableScheduling
@EnableConfigurationProperties({
        ReminderProperties.class,
        MapProperties.class,
        AiProperties.class,
        AgentProperties.class,
        AgentPromptProperties.class,
        WorkflowProperties.class
})
public class MediWiseApplication {
    /**
     * 后端服务启动入口，加载 Spring 容器与外部化配置并启动内嵌 Web 服务器。
     *
     * @param args 命令行启动参数（如 {@code --spring.profiles.active=prod}）
     */
    public static void main(String[] args) {
        SpringApplication.run(MediWiseApplication.class, args);
    }
}
