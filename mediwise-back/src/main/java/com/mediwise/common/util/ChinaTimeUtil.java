package com.mediwise.common.util;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;

/**
 * 基于 {@link ZoneId#of(String) Asia/Shanghai} 的日期时间格式化与周起算工具。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public class ChinaTimeUtil {

    /** 统一业务时区：中国标准时间（Asia/Shanghai） */
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    /** 日期格式：yyyy-MM-dd */
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    /** 时分格式：HH:mm（24 小时制） */
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    /** 日期时间格式：yyyy-MM-dd HH:mm:ss */
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 获取当前 Asia/Shanghai 时区的带时区时间。
     *
     * @return 当前时刻的 {@link ZonedDateTime}
     */
    public static ZonedDateTime now() {
        return ZonedDateTime.now(ZONE);
    }

    /**
     * 获取当前日期字符串。
     *
     * @return 格式为 {@code yyyy-MM-dd} 的今天日期
     */
    public static String todayString() {
        return now().format(DATE_FMT);
    }

    /**
     * 获取当前时分字符串。
     *
     * @return 格式为 {@code HH:mm} 的当前时间
     */
    public static String currentTimeString() {
        return now().format(TIME_FMT);
    }

    /**
     * 获取当前日期时间字符串。
     *
     * @return 格式为 {@code yyyy-MM-dd HH:mm:ss} 的当前时刻
     */
    public static String nowString() {
        return now().format(DATETIME_FMT);
    }

    /**
     * 将指定时间格式化为日期字符串（按入参自身时区取值，不做时区换算）。
     *
     * @param dateTime 待格式化时间
     * @return 格式为 {@code yyyy-MM-dd} 的日期字符串
     */
    public static String dateString(ZonedDateTime dateTime) {
        return dateTime.format(DATE_FMT);
    }

    /**
     * 将指定时间格式化为时分字符串（按入参自身时区取值，不做时区换算）。
     *
     * @param dateTime 待格式化时间
     * @return 格式为 {@code HH:mm} 的时分字符串
     */
    public static String timeString(ZonedDateTime dateTime) {
        return dateTime.format(TIME_FMT);
    }

    /**
     * 解析日期字符串为 Asia/Shanghai 当日零点时间。
     *
     * @param dateStr 格式为 {@code yyyy-MM-dd} 的日期字符串
     * @return 当日 00:00:00 的带时区时间
     * @throws java.time.format.DateTimeParseException 字符串为空或不符合日期格式时抛出
     */
    public static ZonedDateTime parseDate(String dateStr) {
        LocalDate date = LocalDate.parse(dateStr, DATE_FMT);
        return date.atStartOfDay(ZONE);
    }

    /**
     * 解析日期时间字符串为 Asia/Shanghai 时区时间。
     *
     * @param dateTimeStr 格式为 {@code yyyy-MM-dd HH:mm:ss} 的日期时间字符串
     * @return 对应的带时区时间
     * @throws java.time.format.DateTimeParseException 字符串为空或不符合日期时间格式时抛出
     */
    public static ZonedDateTime parseDateTime(String dateTimeStr) {
        LocalDateTime dateTime = LocalDateTime.parse(dateTimeStr, DATETIME_FMT);
        return dateTime.atZone(ZONE);
    }

    /**
     * 获取本周起始日期（周一）。
     *
     * @return 本周一的 {@code yyyy-MM-dd} 字符串
     */
    public static String weekStartString() {
        LocalDate today = now().toLocalDate();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return monday.format(DATE_FMT);
    }

    /**
     * 获取本周结束日期（周日）。
     *
     * @return 本周日的 {@code yyyy-MM-dd} 字符串
     */
    public static String weekEndString() {
        LocalDate today = now().toLocalDate();
        LocalDate sunday = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
        return sunday.format(DATE_FMT);
    }

    /**
     * 获取今天是一周中的第几天（ISO 标准）。
     *
     * @return 星期值：1=周一，依次递增，7=周日
     */
    public static int dayOfWeek() {
        return now().getDayOfWeek().getValue();
    }

    /**
     * 比较两个 {@code HH:mm} 时间字符串的先后（不跨天处理）。
     *
     * @param time1 第一个时间（格式 {@code HH:mm}）
     * @param time2 第二个时间（格式 {@code HH:mm}）
     * @return time1 早于 time2 时返回 true，相等或晚于返回 false
     * @throws java.time.format.DateTimeParseException 任一字符串不符合 {@code HH:mm} 格式时抛出
     */
    public static boolean isBefore(String time1, String time2) {
        LocalTime t1 = LocalTime.parse(time1, TIME_FMT);
        LocalTime t2 = LocalTime.parse(time2, TIME_FMT);
        return t1.isBefore(t2);
    }

    /**
     * 判断 time1 是否晚于 time2（不跨天处理）。
     *
     * @param time1 第一个时间（格式 {@code HH:mm}）
     * @param time2 第二个时间（格式 {@code HH:mm}）
     * @return time1 晚于 time2 时返回 true，相等或早于返回 false
     * @throws java.time.format.DateTimeParseException 任一字符串不符合 {@code HH:mm} 格式时抛出
     */
    public static boolean isAfter(String time1, String time2) {
        LocalTime t1 = LocalTime.parse(time1, TIME_FMT);
        LocalTime t2 = LocalTime.parse(time2, TIME_FMT);
        return t1.isAfter(t2);
    }

    /**
     * 计算两个 {@code HH:mm} 时间相差的分钟数，方向为 {@code time2 - time1}。
     *
     * @param time1 起始时间（格式 {@code HH:mm}）
     * @param time2 结束时间（格式 {@code HH:mm}）
     * @return 分钟差值，time2 早于 time1 时为负数，忽略秒数（截断到整分钟）
     * @throws java.time.format.DateTimeParseException 任一字符串不符合 {@code HH:mm} 格式时抛出
     */
    public static long minutesBetween(String time1, String time2) {
        LocalTime t1 = LocalTime.parse(time1, TIME_FMT);
        LocalTime t2 = LocalTime.parse(time2, TIME_FMT);
        return Duration.between(t1, t2).toMinutes();
    }

    /**
     * 获取今天偏移指定天数后的日期。
     *
     * @param days 偏移天数（正数为未来，负数为过去，0 为今天）
     * @return 偏移后的 {@code yyyy-MM-dd} 日期字符串
     */
    public static String todayPlusDays(int days) {
        return now().toLocalDate().plusDays(days).format(DATE_FMT);
    }
}
