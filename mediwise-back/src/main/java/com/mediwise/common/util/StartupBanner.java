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

    private static final String GREETING = "(♥◠‿◠)ﾉﾞ  智药助理后端启动成功   ლ(´ڡ`ლ)ﾞ";

    private final Environment environment;

    public StartupBanner(Environment environment) {
        this.environment = environment;
    }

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
