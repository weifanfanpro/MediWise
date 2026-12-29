package com.mediwise.common.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.InetAddress;

/**
 * 启动横幅：应用就绪后打印 ASCII 图与运行信息。
 * 监听 ApplicationReadyEvent，保证端口与 Nacos 配置都已加载完成。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Component
public class StartupBanner {

    /** ASCII 艺术字横幅（MediWise 字样） */
    private static final String BANNER = """
                 $$\\      $$\\                 $$\\ $$\\ $$\\      $$\\ $$\\                     \s
                 $$$\\    $$$ |                $$ |\\__|$$ | $\\  $$ |\\__|                    \s
                 $$$$\\  $$$$ | $$$$$$\\   $$$$$$$ |$$\\ $$ |$$$\\ $$ |$$\\  $$$$$$$\\  $$$$$$\\  \s
                 $$\\$$\\$$ $$ |$$  __$$\\ $$  __$$ |$$ |$$ $$ $$\\$$ |$$ |$$  _____|$$  __$$\\ \s
                 $$ \\$$$  $$ |$$$$$$$$ |$$ /  $$ |$$ |$$$$  _$$$$ |$$ |\\$$$$$$\\  $$$$$$$$ |
                 $$ |\\$  /$$ |$$   ____|$$ |  $$ |$$ |$$$  / \\$$$ |$$ | \\____$$\\ $$   ____|
                 $$ | \\_/ $$ |\\$$$$$$$\\ \\$$$$$$$ |$$ |$$  /   \\$$ |$$ |$$$$$$$  |\\$$$$$$$\\ \s
                 \\__|     \\__| \\_______| \\_______|\\__|\\__/     \\__|\\__|\\_______/  \\_______|
                """;

    /** 启动成功问候语文本 */
    private static final String GREETING = "(♥◠‿◠)ﾉﾞ  智药助理后端启动成功   ლ(´ڡ`ლ)ﾞ";

    /** Spring 环境抽象，用于读取端口、激活的 profile、应用名等配置 */
    private final Environment environment;

    /**
     * 通过构造器注入 Spring Environment。
     *
     * @param environment Spring 运行环境对象
     */
    public StartupBanner(Environment environment) {
        this.environment = environment;
    }

    /**
     * 在 Spring Boot 完全就绪（含内嵌容器端口与配置中心加载完成）后输出一次横幅与访问地址。
     * <p>通过 {@link System#out} 一次性整块打印，避免日志框架按行加时间戳把 ASCII 图打散。</p>
     */
    @EventListener(ApplicationReadyEvent.class)
    public void printBanner() {
        String port = environment.getProperty("server.port", "8080");
        String profiles = String.join(",", environment.getActiveProfiles());
        if (profiles.isEmpty()) {
            profiles = "default";
        }
        String appName = environment.getProperty("spring.application.name", "mediwise");
        String host;
        try {
            host = InetAddress.getLocalHost().getHostAddress();
        } catch (Exception e) {
            host = "localhost";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("\n");
        sb.append(BANNER);
        sb.append("\n");
        sb.append("    ").append(GREETING).append("\n\n");
        sb.append("    ------------------------------------------------------------\n");
        sb.append(String.format("    应用名称 : %s%n", appName));
        sb.append(String.format("    运行环境 : %s%n", profiles));
        sb.append(String.format("    本机访问 : http://localhost:%s%n", port));
        sb.append(String.format("    局域网   : http://%s:%s%n", host, port));
        sb.append(String.format("    接口前缀 : /api/app  /api/admin%n"));
        sb.append("    ------------------------------------------------------------\n");

        // 一次性输出，避免日志框架按行加时间戳导致 ASCII 图错位
        System.out.println(sb);
    }
}
