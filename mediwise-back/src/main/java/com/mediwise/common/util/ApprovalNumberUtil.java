package com.mediwise.common.util;

import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 批准文号解析：从「国药准字X……」推断字母类别与是否国药。
 *
 * @author mediwise
 * @date 2026/12/11
 */
public final class ApprovalNumberUtil {

    /** 匹配「国药准字」及其后紧跟的类别字母（忽略大小写与中间空白）的正则 */
    private static final Pattern GUOYAO = Pattern.compile("国药准字\\s*([A-Za-z])", Pattern.CASE_INSENSITIVE);

    /** 国药准字字母 → 分类名称 */
    private static final Map<String, String> LETTER_CATEGORY = Map.of(
            "H", "化学药品",
            "Z", "中成药",
            "S", "生物制品",
            "J", "进口药品",
            "B", "保健药品",
            "T", "体外诊断试剂",
            "F", "药用辅料"
    );

    /** 工具类禁止实例化。 */
    private ApprovalNumberUtil() {
    }

    /**
     * 是否含国药准字。
     *
     * @param approvalNumber 批准文号
     * @return true=国药
     */
    public static boolean isNationalDrug(String approvalNumber) {
        return StringUtils.hasText(approvalNumber) && approvalNumber.contains("国药准字");
    }

    /**
     * 根据批准文号字母推断分类；无法识别时返回空串。
     *
     * @param approvalNumber 批准文号
     * @return 分类中文名
     */
    public static String inferCategory(String approvalNumber) {
        if (!StringUtils.hasText(approvalNumber)) {
            return "";
        }
        Matcher matcher = GUOYAO.matcher(approvalNumber.trim());
        if (!matcher.find()) {
            return "";
        }
        String letter = matcher.group(1).toUpperCase(Locale.ROOT);
        return LETTER_CATEGORY.getOrDefault(letter, "");
    }
}
