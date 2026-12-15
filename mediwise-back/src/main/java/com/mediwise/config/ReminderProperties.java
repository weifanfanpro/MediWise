package com.mediwise.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 用药提醒与看板相关的可调规则。
 * <p>配置前缀 {@code mediwise.reminder}，只从 Nacos {@code mediwise.yaml} 读取，
 * 避免在业务代码或本地 application.yml 写死分钟数、天数、cron。</p>
 *
 * <pre>
 * 状态窗口示意（到点时刻 = 0）：
 *   &lt; -dueAheadMinutes          → notYet（未到，不可打卡）
 *   [-dueAheadMinutes, overdueAfterMinutes] → due（待服，可打卡加分）
 *   &gt; overdueAfterMinutes       → overdue（逾期，不可打卡）
 * 系统闹钟仍在计划时刻准点响；若窗口内已打卡则取消当日闹钟。
 * </pre>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Data
@ConfigurationProperties(prefix = "mediwise.reminder")
public class ReminderProperties {

    /**
     * 到点前多少分钟进入「待服 / 可打卡」窗口。
     * 默认 30：例如 12:00 的提醒，11:30 起可打卡。
     */
    private int dueAheadMinutes = 30;

    /**
     * 到点后多少分钟内仍算「待服 / 可打卡」；超过则「逾期」且不可再打。
     * 默认 30：例如 12:00 的提醒，12:30 前可打，之后逾期。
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
