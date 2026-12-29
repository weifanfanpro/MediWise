package com.mediwise.service.ai;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.ApprovalNumberUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.response.MedicineSuggestionVO;
import com.mediwise.dto.response.WebSearchHitVO;
import com.mediwise.entity.Medicine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 药品场景下 DeepSeek 外调：OCR、结构化解析、网页搜索与搜索摘要整理。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeepSeekMedicineClient {

    /** DeepSeek 模型、接口地址、超时与搜索参数配置。 */
    private final AiProperties aiProperties;
    /** 外部化提示词配置（结构解析、联网复查建议等 prompt 模板）。 */
    private final AgentPromptProperties promptProperties;

    /** OCR 结果里的布局定位标记，整理前去掉，只留可读文字。 */
    private static final Pattern OCR_BOX_MARK = Pattern.compile(
            "<[^\\n>]{0,40}box[^\\n>]{0,40}>\\[\\[[^\\]]+\\]\\]<[^\\n>]{0,40}/box[^\\n>]{0,40}>",
            Pattern.CASE_INSENSITIVE);
    /** OCR 结果里的引用标签（如 ref 起止标记），整理前剔除。 */
    private static final Pattern OCR_REF_MARK = Pattern.compile(
            "<[^\\n>]{0,40}/?ref[^\\n>]{0,40}>",
            Pattern.CASE_INSENSITIVE);

    /**
     * 校验 DeepSeek API Key 是否已配置。
     *
     * @throws BizException API Key 为空或空白时抛出 {@code AI_SERVICE_UNAVAILABLE}
     */
    public void ensureConfigured() {
        if (aiProperties.getDeepseekApiKey() == null || aiProperties.getDeepseekApiKey().isBlank()) {
            log.error("AI 未配置 API Key，请检查 Nacos mediwise-agent.yaml → mediwise.ai.deepseek-api-key");
            throw new BizException(AI_SERVICE_UNAVAILABLE);
        }
    }

    /**
     * DeepSeek OCR：multipart purpose + file → 合并 pages[].text。
     * 请求超时取 max(30s, 配置值)；响应允许包含前置换行保活字符，解析前统一 trim；
     * 单页输出因 length 截断时记 warn 日志但仍拼接已识别内容。
     *
     * @param fileBytes 图片文件字节数组
     * @param fileName  文件名（随 multipart 传递）
     * @return 去除布局/引用标记后合并的多页文本，所有页为空时返回 {@code ""}
     * @throws BizException 网络异常（{@code OCR_NETWORK_ERROR}）、响应为空（{@code OCR_RESPONSE_EMPTY}）、返回 error 字段（{@code IMAGE_RECOGNIZE_FAILED}）时抛出
     */
    public String ocr(byte[] fileBytes, String fileName) {
        String purpose = blankToDefault(aiProperties.getOcrPurpose(), "text_recognition");
        String url = aiProperties.ocrUrl();
        log.info("调用 DeepSeek OCR，url={}, purpose={}, file={}, bytes={}",
                url, purpose, fileName, fileBytes.length);

        String result;
        try {
            result = HttpRequest.post(url)
                    .header("Authorization", "Bearer " + aiProperties.getDeepseekApiKey())
                    .form("purpose", purpose)
                    .form("file", fileBytes, fileName)
                    .timeout(Math.max(30_000, aiProperties.getOcrTimeoutMs()))
                    .execute()
                    .body();
        } catch (Exception e) {
            log.error("DeepSeek OCR 网络异常", e);
            throw new BizException(OCR_NETWORK_ERROR);
        }

        if (result == null || result.isBlank()) {
            throw new BizException(OCR_RESPONSE_EMPTY);
        }

        // 文档说明：识别过程可能先推送换行保活，整段仍可按 JSON 解析
        JSONObject json = JSONUtil.parseObj(result.trim());
        if (json.containsKey("error")) {
            String errMsg = json.getJSONObject("error").getStr("message");
            log.error("DeepSeek OCR 错误: {}", errMsg);
            throw new BizException(IMAGE_RECOGNIZE_FAILED);
        }

        JSONArray pages = json.getJSONArray("pages");
        if (pages == null || pages.isEmpty()) {
            return "";
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) {
            JSONObject page = pages.getJSONObject(i);
            String text = cleanOcrText(page.getStr("text"));
            if (text.isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(text);
            String finish = page.getStr("finish_reason");
            if ("length".equalsIgnoreCase(finish)) {
                log.warn("OCR 第 {} 页输出被截断(finish_reason=length)", page.getInt("index", i));
            }
        }
        return sb.toString();
    }

    /**
     * OpenAI 兼容 Chat Completions：仅文本，把 OCR 结果整理为固定字段 JSON。
     * 提示词取自 Nacos 配置的 structure 模板，temperature 使用结构化配置值，非流式调用。
     *
     * @param ocrText OCR 合并后的药品文字
     * @return 解析并映射后的药品档案实体（未落库）
     * @throws BizException 提示词缺失或 AI 未配置（{@code AI_SERVICE_UNAVAILABLE}）、接口返回 error 或网络/JSON 异常（{@code AI_ORGANIZE_FAILED}）、choices 为空（{@code AI_ORGANIZE_EMPTY}）、内容为空（{@code AI_ORGANIZE_NO_MEDICINE}）或商品名未识别（{@code MEDICINE_NAME_UNRECOGNIZED}）时抛出
     */
    public Medicine structureParse(String ocrText) {
        try {
            String userContent = requirePrompt(promptProperties.getStructure(), "structure")
                    + "\n\nOCR文字：\n"
                    + ocrText;

            JSONObject body = JSONUtil.createObj();
            body.set("model", aiProperties.getDeepseekModel());
            body.set("messages", JSONUtil.createArray()
                    .put(JSONUtil.createObj()
                            .set("role", "user")
                            .set("content", userContent)));
            body.set("temperature", aiProperties.getStructureTemperature());
            body.set("stream", false);

            String url = aiProperties.chatCompletionsUrl();
            log.info("调用 DeepSeek 结构化，model={}, ocrChars={}, url={}",
                    aiProperties.getDeepseekModel(), ocrText.length(), url);

            String result = HttpUtil.createPost(url)
                    .header("Authorization", "Bearer " + aiProperties.getDeepseekApiKey())
                    .header("Content-Type", "application/json")
                    .body(body.toString())
                    .timeout(Math.max(30_000, aiProperties.getStructureTimeoutMs()))
                    .execute()
                    .body();

            JSONObject json = JSONUtil.parseObj(result);
            if (json.containsKey("error")) {
                String errMsg = json.getJSONObject("error").getStr("message");
                log.error("DeepSeek 结构化错误: {}", errMsg);
                throw new BizException(AI_ORGANIZE_FAILED);
            }

            JSONArray choices = json.getJSONArray("choices");
            if (choices == null || choices.isEmpty()) {
                throw new BizException(AI_ORGANIZE_EMPTY);
            }

            String rawContent = choices.getJSONObject(0)
                    .getJSONObject("message")
                    .getStr("content");
            if (rawContent == null || rawContent.isBlank()) {
                throw new BizException(AI_ORGANIZE_NO_MEDICINE);
            }

            return mapMedicine(JSONUtil.parseObj(stripMarkdownFence(rawContent)));
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("DeepSeek 结构化失败", e);
            throw new BizException(AI_ORGANIZE_FAILED);
        }
    }

    /**
     * DeepSeek 网页搜索 POST /v1/tools/search
     * 请求数量限制在 1～50，need_content=false（不抓正文），ori_question 截断至 128 字符；超时取 max(15s, 配置值)。
     *
     * @param query      搜索关键词
     * @param oriQuestion 原始问题或药品名（传入 ori_question，null 时转为空串）
     * @return 搜索结果列表，接口无 results 字段时返回空列表
     * @throws BizException 网络异常、返回 error 字段或 HTTP 非预期内容（{@code WEB_SEARCH_FAILED}）时抛出
     */
    public List<WebSearchHitVO> search(String query, String oriQuestion) {
        JSONObject body = JSONUtil.createObj();
        body.set("query", query);
        body.set("count", Math.min(50, Math.max(1, aiProperties.getSearchCount())));
        body.set("need_content", false);
        body.set("ori_question", truncate(oriQuestion, 128));

        String url = aiProperties.searchUrl();
        log.info("调用 DeepSeek 网页搜索，url={}, query={}", url, query);

        String result;
        try {
            result = HttpUtil.createPost(url)
                    .header("Authorization", "Bearer " + aiProperties.getDeepseekApiKey())
                    .header("Content-Type", "application/json")
                    .body(body.toString())
                    .timeout(Math.max(15_000, aiProperties.getSearchTimeoutMs()))
                    .execute()
                    .body();
        } catch (Exception e) {
            log.error("DeepSeek 网页搜索网络异常", e);
            throw new BizException(WEB_SEARCH_FAILED);
        }

        JSONObject json = JSONUtil.parseObj(result);
        if (json.containsKey("error")) {
            String errMsg = json.getJSONObject("error").getStr("message");
            log.error("DeepSeek 网页搜索错误: {}", errMsg);
            throw new BizException(WEB_SEARCH_FAILED);
        }

        JSONArray results = json.getJSONArray("results");
        List<WebSearchHitVO> hits = new ArrayList<>();
        if (results == null) {
            return hits;
        }
        for (int i = 0; i < results.size(); i++) {
            JSONObject item = results.getJSONObject(i);
            hits.add(WebSearchHitVO.builder()
                    .rerankScore(item.getDouble("rerank_score"))
                    .title(item.getStr("title"))
                    .url(item.getStr("url"))
                    .snippet(item.getStr("snippet"))
                    .summary(item.getStr("summary"))
                    .siteName(item.getStr("site_name"))
                    .siteIcon(item.getStr("site_icon"))
                    .date(item.getStr("date"))
                    .authority(item.getInt("authority"))
                    .build());
        }
        return hits;
    }

    /**
     * 用搜索摘要调用 Chat Completions 整理建议字段。
     * 取前 5 条搜索结果的摘要（summary 为空时回落 snippet）与商品名/通用名拼入 web-verify 提示词；
     * 本方法为联网复查的增强步骤，任何失败（error 字段、空 choices、空内容或解析异常）均降级返回 null，
     * 由上层决定是否仅展示原始搜索结果；批准文号类别与是否基药由本地工具推断。
     *
     * @param tradeName   当前药档商品名，可为 null
     * @param genericName 当前药档通用名，可为 null
     * @param hits        网页搜索结果列表（非 null）
     * @return 整理出的药品修改建议，失败时返回 null
     */
    public MedicineSuggestionVO suggestFromHits(String tradeName, String genericName,
                                                List<WebSearchHitVO> hits) {
        StringBuilder sb = new StringBuilder();
        sb.append("商品名：").append(tradeName == null ? "" : tradeName)
                .append("\n通用名：").append(genericName == null ? "" : genericName)
                .append("\n\n搜索摘要：\n");
        // 仅取前 5 条摘要，控制 token 消耗并降低噪声
        int limit = Math.min(hits.size(), 5);
        for (int i = 0; i < limit; i++) {
            WebSearchHitVO hit = hits.get(i);
            sb.append("[").append(i + 1).append("] ")
                    .append(hit.getTitle() == null ? "" : hit.getTitle())
                    .append(" | ")
                    .append(hit.getSiteName() == null ? "" : hit.getSiteName())
                    .append("\n");
            String text = hit.getSummary();
            if (text == null || text.isBlank()) {
                text = hit.getSnippet();
            }
            if (text != null) {
                sb.append(text).append("\n\n");
            }
        }

        try {
            JSONObject body = JSONUtil.createObj();
            body.set("model", aiProperties.getDeepseekModel());
            body.set("messages", JSONUtil.createArray()
                    .put(JSONUtil.createObj()
                            .set("role", "user")
                            .set("content", requirePrompt(promptProperties.getWebVerify(), "web-verify") + "\n\n" + sb)));
            body.set("temperature", aiProperties.getStructureTemperature());
            body.set("stream", false);

            String result = HttpUtil.createPost(aiProperties.chatCompletionsUrl())
                    .header("Authorization", "Bearer " + aiProperties.getDeepseekApiKey())
                    .header("Content-Type", "application/json")
                    .body(body.toString())
                    .timeout(Math.max(30_000, aiProperties.getStructureTimeoutMs()))
                    .execute()
                    .body();

            JSONObject json = JSONUtil.parseObj(result);
            if (json.containsKey("error")) {
                log.warn("联网复查结构化失败: {}", json.getJSONObject("error").getStr("message"));
                return null;
            }
            JSONArray choices = json.getJSONArray("choices");
            if (choices == null || choices.isEmpty()) {
                return null;
            }
            String content = choices.getJSONObject(0).getJSONObject("message").getStr("content");
            if (content == null || content.isBlank()) {
                return null;
            }
            JSONObject obj = JSONUtil.parseObj(stripMarkdownFence(content));
            String trade = blankToNull(obj.getStr("tradeName", obj.getStr("name")));
            String approvalNumber = blankToNull(obj.getStr("approvalNumber"));
            return MedicineSuggestionVO.builder()
                    .tradeName(trade)
                    .genericName(blankToNull(obj.getStr("genericName")))
                    .name(trade)
                    .indication(blankToNull(obj.getStr("indication")))
                    .dosageSummary(blankToNull(obj.getStr("dosageSummary")))
                    .isQuantifiable(obj.getBool("isQuantifiable"))
                    .doseText(cleanDoseText(obj.getStr("doseText")))
                    .totalAmountText(blankToNull(obj.getStr("totalAmountText")))
                    .usageMethod(blankToNull(obj.getStr("usageMethod")))
                    .dailyFrequency(obj.getInt("dailyFrequency"))
                    .mealTiming(blankToNull(obj.getStr("mealTiming")))
                    .suggestedSlots(blankToNull(obj.getStr("suggestedSlots")))
                    .warnings(readTextOrJoinArray(obj, "warnings"))
                    .contraindications(readTextOrJoinArray(obj, "contraindications"))
                    .manufacturer(blankToNull(obj.getStr("manufacturer")))
                    .approvalNumber(approvalNumber)
                    .category(ApprovalNumberUtil.inferCategory(approvalNumber))
                    .isNationalDrug(ApprovalNumberUtil.isNationalDrug(approvalNumber))
                    .productionBatch(blankToNull(obj.getStr("productionBatch")))
                    .productionDate(blankToNull(obj.getStr("productionDate")))
                    .expiryDate(blankToNull(obj.getStr("expiryDate")))
                    .build();
        } catch (Exception e) {
            log.warn("联网复查结构化异常，仍返回搜索列表", e);
            return null;
        }
    }

    /**
     * 将模型输出的 JSON 对象映射为药品实体，并补全批准文号推断字段与保质期推算。
     *
     * @param medicineJson 模型返回的药品 JSON 对象
     * @return 药品档案实体（未落库）
     * @throws BizException 商品名与 name 均为空白时抛出 {@code MEDICINE_NAME_UNRECOGNIZED}
     */
    private Medicine mapMedicine(JSONObject medicineJson) {
        Medicine medicine = new Medicine();
        // 兼容旧提示词仍返回 name 的场景，避免 Nacos 配置尚未刷新时识别失败。
        medicine.setTradeName(blankToNull(medicineJson.getStr("tradeName", medicineJson.getStr("name"))));
        if (medicine.getTradeName() == null) {
            throw new BizException(MEDICINE_NAME_UNRECOGNIZED);
        }
        medicine.setGenericName(blankToNull(medicineJson.getStr("genericName")));
        medicine.setIndication(blankToNull(medicineJson.getStr("indication")));
        medicine.setDosageSummary(blankToNull(medicineJson.getStr("dosageSummary")));
        medicine.setIsQuantifiable(medicineJson.getBool("isQuantifiable"));
        medicine.setDoseText(cleanDoseText(medicineJson.getStr("doseText")));
        medicine.setTotalAmountText(blankToNull(medicineJson.getStr("totalAmountText")));
        medicine.setUsageMethod(blankToNull(medicineJson.getStr("usageMethod")));
        Integer freq = medicineJson.getInt("dailyFrequency");
        // 每日频次仅在正整数时采纳，0 或负数视为未识别
        medicine.setDailyFrequency(freq != null && freq > 0 ? freq : null);
        medicine.setMealTiming(blankToNull(medicineJson.getStr("mealTiming")));
        medicine.setSuggestedSlots(blankToNull(medicineJson.getStr("suggestedSlots")));
        medicine.setWarnings(readTextOrJoinArray(medicineJson, "warnings"));
        medicine.setContraindications(readTextOrJoinArray(medicineJson, "contraindications"));
        medicine.setManufacturer(blankToNull(medicineJson.getStr("manufacturer")));
        medicine.setApprovalNumber(blankToNull(medicineJson.getStr("approvalNumber")));
        medicine.setCategory(ApprovalNumberUtil.inferCategory(medicine.getApprovalNumber()));
        medicine.setIsNationalDrug(ApprovalNumberUtil.isNationalDrug(medicine.getApprovalNumber()));
        medicine.setProductionBatch(blankToNull(medicineJson.getStr("productionBatch")));
        medicine.setProductionDate(parseDate(medicineJson.getStr("productionDate")));
        medicine.setExpiryDate(parseDate(medicineJson.getStr("expiryDate")));
        // 未直接给出有效期时，尝试按生产日期 + 明确保质期推算
        if (medicine.getExpiryDate() == null && medicine.getProductionDate() != null) {
            medicine.setExpiryDate(calculateExpiry(
                    medicine.getProductionDate(), medicineJson.getStr("shelfLifeText")));
        }
        return medicine;
    }

    /**
     * 兜底剔除单次用量中混入的频次和疗程信息。
     * 按逗号/分号切分片段，过滤“每日X次”“X日为一疗程”“X天疗程”类描述后用中文分号重新拼接。
     *
     * @param value 原始单次用量文本
     * @return 清理后的用量文本，无有效片段时返回 null
     */
    private String cleanDoseText(String value) {
        String text = blankToNull(value);
        if (text == null) {
            return null;
        }
        List<String> parts = Pattern.compile("[，,；;]")
                .splitAsStream(text)
                .map(String::trim)
                .filter(StringUtils::hasText)
                .filter(part -> !part.matches(".*(每[日天]|一[日天]|每天|每日).{0,5}次.*"))
                .filter(part -> !part.matches(".*[\\d一二三四五六七八九十两]+[日天].{0,5}(为|作|算).{0,3}疗程.*"))
                .filter(part -> !part.matches(".*[\\d一二三四五六七八九十两]+天.{0,3}疗程.*"))
                .toList();
        if (parts.isEmpty()) {
            return null;
        }
        return String.join("；", parts);
    }

    /**
     * 按 ISO 格式（yyyy-MM-dd）解析日期字符串，格式不符时容错返回 null。
     *
     * @param value 日期字符串
     * @return 解析后的日期，空值或格式错误时为 null
     */
    private LocalDate parseDate(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * 仅根据明确的年/月/日保质期计算，不猜测缺失的单位或日期。
     *
     * @param productionDate 生产日期
     * @param shelfLifeText  保质期文本（如“24个月”“2年”）
     * @return 推算出的有效期截止日期，文本无明确年/月/日/天单位时返回 null
     */
    private LocalDate calculateExpiry(LocalDate productionDate, String shelfLifeText) {
        if (!StringUtils.hasText(shelfLifeText)) {
            return null;
        }
        Matcher matcher = Pattern.compile("(\\d+)\\s*(?:个)?(年|月|日|天)").matcher(shelfLifeText);
        if (!matcher.find()) {
            return null;
        }
        int amount = Integer.parseInt(matcher.group(1));
        return switch (matcher.group(2)) {
            case "年" -> productionDate.plusYears(amount);
            case "月" -> productionDate.plusMonths(amount);
            default -> productionDate.plusDays(amount);
        };
    }

    /**
     * 读取文本字段：若值为 JSON 数组则以中文分号拼接元素，否则转为字符串；空串或字面量 "null" 归一为 null。
     *
     * @param json 模型返回的 JSON 对象
     * @param key  字段名
     * @return 拼接/清洗后的文本，空值返回 null
     */
    private String readTextOrJoinArray(JSONObject json, String key) {
        Object raw = json.get(key);
        if (raw == null) {
            return null;
        }
        if (raw instanceof JSONArray array) {
            if (array.isEmpty()) {
                return null;
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < array.size(); i++) {
                if (i > 0) {
                    sb.append('；');
                }
                sb.append(String.valueOf(array.get(i)));
            }
            return sb.toString();
        }
        String text = String.valueOf(raw).trim();
        return text.isEmpty() || "null".equalsIgnoreCase(text) ? null : text;
    }

    /**
     * 清洗单页 OCR 文本：剔除布局定位标记与 ref 标签并去首尾空白。
     *
     * @param raw 原始 OCR 页文本
     * @return 清洗后的文本，入参为空时返回 {@code ""}
     */
    private static String cleanOcrText(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String text = OCR_BOX_MARK.matcher(raw).replaceAll("");
        text = OCR_REF_MARK.matcher(text).replaceAll("");
        return text.trim();
    }

    /**
     * 去除模型输出外层的 Markdown 代码块围栏（支持 ```json 或 ```）。
     *
     * @param content 模型原始输出文本
     * @return 去围栏并 trim 后的内容
     */
    private static String stripMarkdownFence(String content) {
        String cleaned = content.trim();
        if (cleaned.startsWith("```json")) {
            cleaned = cleaned.substring(7);
        } else if (cleaned.startsWith("```")) {
            cleaned = cleaned.substring(3);
        }
        if (cleaned.endsWith("```")) {
            cleaned = cleaned.substring(0, cleaned.length() - 3);
        }
        return cleaned.trim();
    }

    /**
     * 字符串去首尾空白，null 或空白串归一化为 null。
     *
     * @param value 原始字符串
     * @return 非空白字符串或 null
     */
    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 字符串去首尾空白后若为空，返回指定默认值。
     *
     * @param value    原始字符串
     * @param fallback 默认值
     * @return 有效值或 fallback
     */
    private static String blankToDefault(String value, String fallback) {
        String normalized = blankToNull(value);
        return normalized == null ? fallback : normalized;
    }

    /**
     * 将字符串去首尾空白并截断到指定最大长度；null 转为空串。
     *
     * @param value    原始字符串
     * @param maxChars 最大字符数
     * @return 截断后的非 null 字符串
     */
    private static String truncate(String value, int maxChars) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() <= maxChars) {
            return trimmed;
        }
        return trimmed.substring(0, maxChars);
    }

    /**
     * 提示词统一来自 mediwise-agent-prompts.yaml，缺失时直接失败以免静默用空 prompt。
     *
     * @param value 提示词原文
     * @param key   提示词配置键名（用于日志定位）
     * @return 去首尾空白后的提示词
     * @throws BizException 提示词为空白时抛出 {@code AI_SERVICE_UNAVAILABLE}
     */
    private static String requirePrompt(String value, String key) {
        if (!StringUtils.hasText(value)) {
            log.error("未配置提示词 mediwise.agent.prompts.{}，请检查 Nacos mediwise-agent-prompts.yaml", key);
            throw new BizException(AI_SERVICE_UNAVAILABLE);
        }
        return value.trim();
    }
}
