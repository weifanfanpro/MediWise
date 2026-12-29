package com.mediwise.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * DeepSeek 连接与限流参数：OCR / Chat Completions / 联网搜索。
 * <p>前缀 {@code mediwise.ai}，统一写在 {@code mediwise-agent.yaml}
 *（Nacos Data ID 同名）；提示词见 {@link com.mediwise.agent.config.AgentPromptProperties}。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@ConfigurationProperties(prefix = "mediwise.ai")
public class AiProperties {

    /** DeepSeek API Key。 */
    private String deepseekApiKey = "";

    /** 对话 / 结构化用的模型（OCR 接口不需要模型名）。 */
    private String deepseekModel = "deepseek-flash";

    /**
     * 深度思考专用模型（可选）。
     * 留空时：若 deepseekModel 为 deepseek-chat 则自动切 deepseek-reasoner，
     * 其余模型沿用 deepseekModel 并通过 thinking 参数控制开关。
     */
    private String deepseekReasonerModel = "";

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
     * 拼接完整的 Chat Completions 请求地址。
     *
     * @return 完整 URL，如 {@code https://api.deepseek.com/chat/completions}；{@code chatCompletionsPath} 为空时回退默认路径
     */
    public String chatCompletionsUrl() {
        return joinUrl(deepseekBaseUrl, chatCompletionsPath, "/chat/completions");
    }

    /**
     * 拼接完整的 OCR 接口请求地址。
     *
     * @return 完整 URL，{@code ocrPath} 为空时回退 {@code /v1/tools/ocr}
     */
    public String ocrUrl() {
        return joinUrl(deepseekBaseUrl, ocrPath, "/v1/tools/ocr");
    }

    /**
     * 拼接完整的网页搜索接口请求地址。
     *
     * @return 完整 URL，{@code searchPath} 为空时回退 {@code /v1/tools/search}
     */
    public String searchUrl() {
        return joinUrl(deepseekBaseUrl, searchPath, "/v1/tools/search");
    }

    /**
     * 规范化拼接 API 根地址与接口路径：去除 base 末尾多余斜杠，为相对路径补齐开头斜杠。
     *
     * @param base        API 根地址，可为 null（视为空串）
     * @param path        接口路径，为 null 或纯空白时使用默认路径
     * @param defaultPath 兜底接口路径，要求自带开头斜杠
     * @return 拼接后的完整 URL
     */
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
