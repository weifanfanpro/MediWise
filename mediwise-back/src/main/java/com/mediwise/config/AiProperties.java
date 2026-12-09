package com.mediwise.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * DeepSeek 配置：OCR 抽字 + OpenAI 兼容 Chat Completions 结构化。
 * <p>前缀 {@code mediwise.ai}，写在 Nacos {@code mediwise.yaml}。</p>
 *
 * @author mediwise
 * @date 2026/12/09
 */
@Data
@ConfigurationProperties(prefix = "mediwise.ai")
public class AiProperties {

    /** DeepSeek API Key。 */
    private String deepseekApiKey = "";

    /** 对话 / 结构化用的模型（OCR 接口不需要模型名）。 */
    private String deepseekModel = "deepseek-flash";

    /** API 根地址，官方 https://api.deepseek.com */
    private String deepseekBaseUrl = "https://api.deepseek.com";

    /** Chat Completions 路径（OpenAI 格式）。 */
    private String chatCompletionsPath = "/chat/completions";

    /** OCR 路径：POST multipart /v1/tools/ocr */
    private String ocrPath = "/v1/tools/ocr";

    /**
     * OCR purpose：text_recognition / rich_layout_recognition。
     * 药盒小字一般用 text_recognition 即可。
     */
    private String ocrPurpose = "text_recognition";

    /** 网页搜索路径：POST /v1/tools/search */
    private String searchPath = "/v1/tools/search";

    /** 联网复查返回条数（1～50）。 */
    private int searchCount = 6;

    /** 网页搜索超时（毫秒）。 */
    private int searchTimeoutMs = 60_000;

    /** 单用户每日 AI 对话次数上限。 */
    private int dailyRateLimit = 30;

    /** 单用户识别次数上限（窗口见 recognizeRateTtlHours）。 */
    private int recognizeDailyLimit = 10;

    /** 识别限流窗口（小时）。 */
    private int recognizeRateTtlHours = 1;

    /** 单次识药最多图片张数。 */
    private int recognizeMaxImages = 6;

    /** 单次 OCR 请求超时（毫秒），官方总时长上限约 180s。 */
    private int ocrTimeoutMs = 180_000;

    /** OCR 文本 → JSON 结构化超时（毫秒）。 */
    private int structureTimeoutMs = 90_000;

    /** 对话 HTTP 超时（毫秒）。 */
    private int chatTimeoutMs = 300_000;

    /** 结构化 temperature。 */
    private double structureTemperature = 0.1;

    /** 对话 temperature。 */
    private double chatTemperature = 0.7;

    /**
     * 将 OCR 文字整理为固定字段 JSON 的提示词。
     * 看不清 / 原文没有的字段必须 null，禁止猜测。
     */
    private String structurePrompt = """
            你是药品说明书信息整理助手。下面是 OCR 识别出的药盒/说明书文字（可能含多张图、含噪声或定位标记）。
            输出要求：
            1) 只返回一个 JSON 对象，不要 markdown 代码块，不要任何其它说明文字。
            2) 必须且只能包含以下固定字段（字段名不可增删、不可改名）：
               name, indication, dosageSummary, isQuantifiable, doseText, totalAmountText,
               usageMethod, dailyFrequency, mealTiming, warnings, contraindications
            3) OCR 文字看不清、不确定、未出现的字段必须返回 null，严禁猜测或编造。
            4) 字段类型约定：
               name/indication/dosageSummary/doseText/totalAmountText/warnings/contraindications：字符串或 null
               isQuantifiable：布尔或 null
               usageMethod：oral/topical/eye/nose/inhalation/injection/other 之一，或 null
               dailyFrequency：正整数或 null
               mealTiming：before/after/empty/none 之一，或 null
               warnings/contraindications 若有多条，合并为一条字符串，用中文分号「；」分隔
            """;

    /** AI 对话 system prompt。 */
    private String chatSystemPrompt = """
            你是智药助理的AI健康咨询助手。你的职责是提供专业的用药指导、药物相互作用查询和健康科普。请注意：1) 你不替代医嘱，对于严重症状建议用户及时就医；2) 基于提供的药品信息给出针对性建议；3) 回答要简洁明了，适合手机阅读。
            """;

    /**
     * 联网复查：根据搜索摘要整理药品字段。
     * 看不清 / 资料不足的字段必须 null。
     */
    private String webVerifyPrompt = """
            你是药品信息核对助手。下面是用户扫药得到的药名，以及联网搜索到的网页摘要。
            请综合可靠摘要整理药品字段，只返回 JSON，不要 markdown。
            必须且只能包含字段：
            name, indication, dosageSummary, isQuantifiable, doseText, totalAmountText,
            usageMethod, dailyFrequency, mealTiming, warnings, contraindications
            规则：摘要中未明确出现或互相矛盾的字段必须返回 null，严禁猜测编造。
            usageMethod 仅允许 oral/topical/eye/nose/inhalation/injection/other 或 null；
            mealTiming 仅允许 before/after/empty/none 或 null；
            warnings/contraindications 多条用中文分号「；」合并。
            """;

    public String chatCompletionsUrl() {
        return joinUrl(deepseekBaseUrl, chatCompletionsPath, "/chat/completions");
    }

    public String ocrUrl() {
        return joinUrl(deepseekBaseUrl, ocrPath, "/v1/tools/ocr");
    }

    public String searchUrl() {
        return joinUrl(deepseekBaseUrl, searchPath, "/v1/tools/search");
    }

    private static String joinUrl(String base, String path, String defaultPath) {
        String b = base == null ? "" : base.trim();
        if (b.endsWith("/")) {
            b = b.substring(0, b.length() - 1);
        }
        String p = path == null || path.isBlank() ? defaultPath : path.trim();
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        return b + p;
    }
}
