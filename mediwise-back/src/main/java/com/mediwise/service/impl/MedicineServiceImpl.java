package com.mediwise.service.impl;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.MinioUtil;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.response.MedicineSuggestionVO;
import com.mediwise.dto.response.WebSearchHitVO;
import com.mediwise.dto.response.WebVerifyResponse;
import com.mediwise.entity.Medicine;
import com.mediwise.entity.UserMedicine;
import com.mediwise.mapper.MedicineMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.MedicineService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static com.mediwise.common.constant.AppConstants.REDIS_RATE_RECOGNIZE;

@Slf4j
@Service
@RequiredArgsConstructor
public class MedicineServiceImpl implements MedicineService {

    private final MedicineMapper medicineMapper;
    private final UserMedicineMapper userMedicineMapper;
    private final MinioUtil minioUtil;
    private final RedisUtil redisUtil;
    private final AiProperties aiProperties;

    /** OCR 结果里的布局定位标记，整理前去掉，只留可读文字。 */
    private static final Pattern OCR_BOX_MARK = Pattern.compile(
            "<[^\\n>]{0,40}box[^\\n>]{0,40}>\\[\\[[^\\]]+\\]\\]<[^\\n>]{0,40}/box[^\\n>]{0,40}>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern OCR_REF_MARK = Pattern.compile(
            "<[^\\n>]{0,40}/?ref[^\\n>]{0,40}>",
            Pattern.CASE_INSENSITIVE);

    @Override
    public Medicine recognize(String userId, MultipartFile file) {
        return recognize(userId, new MultipartFile[]{file});
    }

    @Override
    public Medicine recognize(String userId, MultipartFile[] files) {
        if (files == null || files.length == 0) {
            throw new BizException("请至少上传一张药品图片");
        }
        int maxImages = Math.max(1, aiProperties.getRecognizeMaxImages());
        if (files.length > maxImages) {
            throw new BizException("一次最多上传 " + maxImages + " 张图片");
        }

        String countKey = REDIS_RATE_RECOGNIZE + userId;
        String count = redisUtil.get(countKey);
        int limit = Math.max(1, aiProperties.getRecognizeDailyLimit());
        if (count != null && Integer.parseInt(count) >= limit) {
            throw new BizException("识别次数已达上限，请稍后再试");
        }

        ensureApiKey();

        // 1) 存档 + 2) DeepSeek OCR 抽字 + 合并
        StringBuilder ocrMerged = new StringBuilder();
        int okCount = 0;
        for (int i = 0; i < files.length; i++) {
            MultipartFile file = files[i];
            if (file == null || file.isEmpty()) {
                continue;
            }
            try {
                String imageUrl = minioUtil.uploadScan(file, userId);
                log.info("扫药图上传成功 [{}/{}]: {}", i + 1, files.length, imageUrl);

                byte[] bytes = file.getBytes();
                if (bytes.length == 0) {
                    continue;
                }
                String pageText = callDeepSeekOcr(bytes, resolveFileName(file, i));
                if (pageText == null || pageText.isBlank()) {
                    log.warn("第 {} 张图 OCR 为空，跳过", i + 1);
                    continue;
                }
                okCount++;
                if (ocrMerged.length() > 0) {
                    ocrMerged.append("\n\n----- 第").append(okCount).append("张图片 -----\n");
                } else {
                    ocrMerged.append("----- 第1张图片 -----\n");
                }
                ocrMerged.append(pageText.trim());
            } catch (BizException e) {
                throw e;
            } catch (Exception e) {
                log.error("第 {} 张图处理失败", i + 1, e);
                throw new BizException("图片识别失败，请重试");
            }
        }

        if (ocrMerged.length() == 0) {
            throw new BizException("未能识别出文字，请换更清晰的药盒/说明书照片");
        }

        // 3) 文本模型按固定字段整理成 JSON 并落库
        Medicine medicine = callStructureParse(ocrMerged.toString());
        medicine.setLastScanAt(LocalDateTime.now());
        medicine.setCreatedAt(LocalDateTime.now());
        medicine.setUpdatedAt(LocalDateTime.now());
        // 仅写入用户扫药档案 medicines；药品库 medicine_library 改由管理端维护，用户侧只读
        medicineMapper.insert(medicine);

        redisUtil.increment(countKey);
        if (count == null) {
            long ttlHours = Math.max(1, aiProperties.getRecognizeRateTtlHours());
            redisUtil.expire(countKey, ttlHours, TimeUnit.HOURS);
        }

        return medicine;
    }

    @Override
    public String uploadImage(String userId, MultipartFile file) {
        return minioUtil.uploadScan(file, userId);
    }

    @Override
    public Medicine getById(Long id) {
        Medicine medicine = medicineMapper.selectById(id);
        if (medicine == null) {
            throw new BizException("药品不存在");
        }
        return medicine;
    }

    @Override
    public Medicine getByName(String name) {
        return medicineMapper.selectOne(
                new LambdaQueryWrapper<Medicine>()
                        .eq(Medicine::getName, name)
                        .last("LIMIT 1"));
    }

    @Override
    public Medicine create(Medicine medicine) {
        LocalDateTime now = LocalDateTime.now();
        medicine.setCreatedAt(now);
        medicine.setUpdatedAt(now);
        medicineMapper.insert(medicine);
        return medicine;
    }

    @Override
    public void update(Medicine medicine) {
        if (medicine.getId() == null) {
            throw new BizException("药品 ID 不能为空");
        }
        Medicine existing = getById(medicine.getId());
        existing.setName(medicine.getName());
        existing.setIndication(medicine.getIndication());
        existing.setDosageSummary(medicine.getDosageSummary());
        existing.setIsQuantifiable(medicine.getIsQuantifiable());
        existing.setDoseText(medicine.getDoseText());
        existing.setTotalAmountText(medicine.getTotalAmountText());
        existing.setUsageMethod(medicine.getUsageMethod());
        existing.setDailyFrequency(medicine.getDailyFrequency());
        existing.setMealTiming(medicine.getMealTiming());
        existing.setSuggestedSlots(medicine.getSuggestedSlots());
        existing.setWarnings(medicine.getWarnings());
        existing.setContraindications(medicine.getContraindications());
        existing.setUpdatedAt(LocalDateTime.now());
        medicineMapper.updateById(existing);
    }

    @Override
    public void discard(Long medicineId) {
        if (medicineId == null) {
            throw new BizException("药品 ID 不能为空");
        }
        Medicine existing = medicineMapper.selectById(medicineId);
        if (existing == null) {
            // 已不存在视为作废成功，便于客户端幂等返回
            return;
        }
        Long refs = userMedicineMapper.selectCount(
                new LambdaQueryWrapper<UserMedicine>().eq(UserMedicine::getMedicineId, medicineId));
        if (refs != null && refs > 0) {
            throw new BizException("该药品已加入药箱，无法作废扫描结果");
        }
        medicineMapper.deleteById(medicineId);
    }

    @Override
    public WebVerifyResponse webVerify(Long medicineId) {
        ensureApiKey();
        Medicine medicine = getById(medicineId);
        String name = blankToNull(medicine.getName());
        if (name == null) {
            throw new BizException("药品名称缺失，无法联网复查");
        }

        // 搜索词控制在 128 字符内（DeepSeek 限制）
        String query = truncate("药品 " + name + " 说明书 用法用量 适应症 注意事项", 128);
        List<WebSearchHitVO> hits = callDeepSeekSearch(query, name);
        MedicineSuggestionVO suggestion = null;
        if (!hits.isEmpty()) {
            suggestion = structureFromSearch(name, hits);
        }

        return WebVerifyResponse.builder()
                .query(query)
                .results(hits)
                .suggestion(suggestion)
                .build();
    }

    /**
     * DeepSeek 网页搜索 POST /v1/tools/search
     */
    private List<WebSearchHitVO> callDeepSeekSearch(String query, String oriQuestion) {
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
            throw new BizException("联网搜索失败，请稍后重试");
        }

        JSONObject json = JSONUtil.parseObj(result);
        if (json.containsKey("error")) {
            String errMsg = json.getJSONObject("error").getStr("message");
            throw new BizException("联网搜索失败：" + (errMsg != null ? errMsg : "未知错误"));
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

    /** 用搜索摘要调用 Chat Completions 整理建议字段。 */
    private MedicineSuggestionVO structureFromSearch(String medicineName, List<WebSearchHitVO> hits) {
        StringBuilder sb = new StringBuilder();
        sb.append("药名：").append(medicineName).append("\n\n搜索摘要：\n");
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
                            .set("content", aiProperties.getWebVerifyPrompt() + "\n\n" + sb)));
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
            return MedicineSuggestionVO.builder()
                    .name(blankToNull(obj.getStr("name")))
                    .indication(blankToNull(obj.getStr("indication")))
                    .dosageSummary(blankToNull(obj.getStr("dosageSummary")))
                    .isQuantifiable(obj.getBool("isQuantifiable"))
                    .doseText(blankToNull(obj.getStr("doseText")))
                    .totalAmountText(blankToNull(obj.getStr("totalAmountText")))
                    .usageMethod(blankToNull(obj.getStr("usageMethod")))
                    .dailyFrequency(obj.getInt("dailyFrequency"))
                    .mealTiming(blankToNull(obj.getStr("mealTiming")))
                    .warnings(readTextOrJoinArray(obj, "warnings"))
                    .contraindications(readTextOrJoinArray(obj, "contraindications"))
                    .build();
        } catch (Exception e) {
            log.warn("联网复查结构化异常，仍返回搜索列表", e);
            return null;
        }
    }

    /**
     * DeepSeek OCR：multipart purpose + file → 合并 pages[].text。
     */
    private String callDeepSeekOcr(byte[] fileBytes, String fileName) {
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
            throw new BizException("OCR 服务网络异常，请稍后重试");
        }

        if (result == null || result.isBlank()) {
            throw new BizException("OCR 返回为空，请重试");
        }

        // 文档说明：识别过程可能先推送换行保活，整段仍可按 JSON 解析
        JSONObject json = JSONUtil.parseObj(result.trim());
        if (json.containsKey("error")) {
            String errMsg = json.getJSONObject("error").getStr("message");
            log.error("DeepSeek OCR 错误: {}", errMsg);
            throw new BizException("OCR 识别失败：" + (errMsg != null ? errMsg : "未知错误"));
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
     */
    private Medicine callStructureParse(String ocrText) {
        try {
            String userContent = aiProperties.getStructurePrompt()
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
                throw new BizException("AI整理失败：" + (errMsg != null ? errMsg : "未知错误"));
            }

            JSONArray choices = json.getJSONArray("choices");
            if (choices == null || choices.isEmpty()) {
                throw new BizException("AI整理返回为空，请重试");
            }

            String rawContent = choices.getJSONObject(0)
                    .getJSONObject("message")
                    .getStr("content");
            if (rawContent == null || rawContent.isBlank()) {
                throw new BizException("AI未能整理出药品信息，请换更清晰的图片");
            }

            return mapMedicine(JSONUtil.parseObj(stripMarkdownFence(rawContent)));
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("DeepSeek 结构化失败", e);
            throw new BizException("AI整理失败，请重试");
        }
    }

    private Medicine mapMedicine(JSONObject medicineJson) {
        Medicine medicine = new Medicine();
        medicine.setName(blankToNull(medicineJson.getStr("name")));
        if (medicine.getName() == null) {
            throw new BizException("未能识别药品名称，请换更清晰的图片");
        }
        medicine.setIndication(blankToNull(medicineJson.getStr("indication")));
        medicine.setDosageSummary(blankToNull(medicineJson.getStr("dosageSummary")));
        medicine.setIsQuantifiable(medicineJson.getBool("isQuantifiable"));
        medicine.setDoseText(blankToNull(medicineJson.getStr("doseText")));
        medicine.setTotalAmountText(blankToNull(medicineJson.getStr("totalAmountText")));
        medicine.setUsageMethod(blankToNull(medicineJson.getStr("usageMethod")));
        Integer freq = medicineJson.getInt("dailyFrequency");
        medicine.setDailyFrequency(freq != null && freq > 0 ? freq : null);
        medicine.setMealTiming(blankToNull(medicineJson.getStr("mealTiming")));
        medicine.setWarnings(readTextOrJoinArray(medicineJson, "warnings"));
        medicine.setContraindications(readTextOrJoinArray(medicineJson, "contraindications"));
        return medicine;
    }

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

    private void ensureApiKey() {
        if (aiProperties.getDeepseekApiKey() == null || aiProperties.getDeepseekApiKey().isBlank()) {
            throw new BizException("AI 未配置 API Key，请检查 Nacos mediwise.ai.deepseek-api-key");
        }
    }

    private static String cleanOcrText(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String text = OCR_BOX_MARK.matcher(raw).replaceAll("");
        text = OCR_REF_MARK.matcher(text).replaceAll("");
        return text.trim();
    }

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

    private static String resolveFileName(MultipartFile file, int index) {
        String name = file.getOriginalFilename();
        if (name != null && !name.isBlank()) {
            return name;
        }
        String mime = file.getContentType();
        if (mime != null && mime.contains("png")) {
            return "medicine_" + index + ".png";
        }
        if (mime != null && mime.contains("webp")) {
            return "medicine_" + index + ".webp";
        }
        return "medicine_" + index + ".jpg";
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String blankToDefault(String value, String fallback) {
        String normalized = blankToNull(value);
        return normalized == null ? fallback : normalized;
    }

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
}
