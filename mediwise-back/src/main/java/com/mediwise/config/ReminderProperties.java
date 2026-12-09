package com.mediwise.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 用药提醒与看板相关的可调规则。
 * <p>配置前缀 {@code mediwise.reminder}，写在 Nacos {@code mediwise.yaml}
 *（或本地 application.yml）中，避免在业务代码里写死分钟数、天数、cron。</p>
 *
 * <pre>
 * 状态窗口示意（到点时刻 = 0）：
 *   &lt; -dueAheadMinutes          → notYet（未到）
 *   [-dueAheadMinutes, overdueAfterMinutes] → due（待服）
 *   &gt; overdueAfterMinutes       → overdue（逾期）
 * </pre>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Data
@ConfigurationProperties(prefix = "mediwise.reminder")
public class ReminderProperties {

    /**
     * 到点前多少分钟进入「待服」窗口。
     * 0 表示正点之后才算待服（兼容旧逻辑）。
     */
    private int dueAheadMinutes = 0;

    /**
     * 到点后多少分钟内仍算「待服」；超过则判定为「逾期」。
     */
    private int overdueAfterMinutes = 30;

    /**
     * 低库存预警阈值：按当前用量估算，剩余可用天数 ≤ 该值则提示。
     */
    private int lowStockDaysThreshold = 3;

    /**
     * 服药历史接口未传 days 时的默认查询天数。
     */
    private int historyDefaultDays = 7;

    /**
     * 周漏服统计定时任务 cron（Spring 六位：秒 分 时 日 月 周）。
     * 默认每天 00:05 执行。
     */
    private String missedStatsCron = "0 5 0 * * ?";
}
