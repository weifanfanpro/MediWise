package com.mediwise;

import com.mediwise.config.AiProperties;
import com.mediwise.config.MapProperties;
import com.mediwise.config.ReminderProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@MapperScan("com.mediwise.mapper")
@EnableScheduling
@EnableConfigurationProperties({ReminderProperties.class, MapProperties.class, AiProperties.class})
public class MediWiseApplication {
    public static void main(String[] args) {
        SpringApplication.run(MediWiseApplication.class, args);
    }
}
