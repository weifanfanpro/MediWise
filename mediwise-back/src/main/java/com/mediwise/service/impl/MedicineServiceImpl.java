package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.MinioUtil;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.common.util.ApprovalNumberUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.common.converter.MedicineConverter;
import com.mediwise.dto.request.UpdateMedicineRequest;
import com.mediwise.dto.response.MedicineResponse;
import com.mediwise.dto.response.MedicineSuggestionVO;
import com.mediwise.dto.response.WebSearchHitVO;
import com.mediwise.dto.response.WebVerifyResponse;
import com.mediwise.entity.Medicine;
import com.mediwise.entity.UserMedicine;
import com.mediwise.mapper.MedicineMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.MedicineService;
import com.mediwise.service.ai.DeepSeekMedicineClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.mediwise.common.constant.AppConstants.REDIS_RATE_RECOGNIZE;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 用户药品与扫药识别服务实现，维护用户药箱条目 {@code medicines}。
 * <p>实现：扫药识别（MinIO 存档 + DeepSeek OCR 合并 + 结构化落 medicines）、联网复查与基于 Redis 的每日识别频率限制。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MedicineServiceImpl implements MedicineService {

    /** 用户扫药档案 medicines 表数据访问器。 */
    private final MedicineMapper medicineMapper;
    /** 用户药箱条目数据访问器，作废药档前用于检查是否被药箱引用。 */
    private final UserMedicineMapper userMedicineMapper;
    /** MinIO 对象存储工具，负责扫药图片与外部文件上传。 */
    private final MinioUtil minioUtil;
    /** Redis 工具，用于记录用户每日识别次数。 */
    private final RedisUtil redisUtil;
    /** AI 配置项（识别图片数上限、每日限额、频率窗口时长等）。 */
    private final AiProperties aiProperties;
    /** DeepSeek 外部调用客户端（OCR、结构化解析、网页搜索与摘要整理）。 */
    private final DeepSeekMedicineClient deepSeekMedicineClient;

    /**
     * {@inheritDoc}
     * <p>实现：包装为单元素数组后委托多图识别方法，共享同一套限额与落库逻辑。</p>
     * <p>副作用：图片上传 MinIO、写入 medicines、累加 Redis 识别次数。</p>
     * @throws BizException 图片为空、超出数量限制、触发频率限制或识别失败时抛出
     */
    @Override
    public MedicineResponse recognize(String userId, MultipartFile file) {
        return recognize(userId, new MultipartFile[]{file});
    }

    /**
     * {@inheritDoc}
     * <p>实现：先校验图片数量与 Redis 每日识别限额（键 {@code rate:recognize:{userId}}），再逐张上传 MinIO 并调用 OCR；
     * 合并各张有效 OCR 文本后一次性结构化解析并写入 medicines（用户侧只写扫药档案，不写药品库），成功后递增计数并设置首次过期时间。
     * 单张非业务异常会中断整体流程并抛识别失败；空文件跳过且不计入合并文本。</p>
     * @throws BizException 未传图片、超过单次上限、达到每日限额、OCR 全文为空或模型/上传异常时抛出
     */
    @Override
    public MedicineResponse recognize(String userId, MultipartFile[] files) {
        if (files == null || files.length == 0) {
            throw new BizException(MEDICINE_IMAGE_AT_LEAST_ONE);
        }
        int maxImages = Math.max(1, aiProperties.getRecognizeMaxImages());
        if (files.length > maxImages) {
            throw new BizException(String.format(MAX_UPLOAD_IMAGES_TEMPLATE, maxImages));
        }

        // 按用户维度读取 Redis 识别计数，达到当日限额直接拒绝（在 OCR 外调前拦截以节省模型成本）
        String countKey = REDIS_RATE_RECOGNIZE + userId;
        String count = redisUtil.get(countKey);
        int limit = Math.max(1, aiProperties.getRecognizeDailyLimit());
        if (count != null && Integer.parseInt(count) >= limit) {
            throw new BizException(RECOGNIZE_RATE_LIMIT);
        }

        deepSeekMedicineClient.ensureConfigured();

        // 1) MinIO 存档 + 2) DeepSeek OCR 抽字并按图片顺序合并文本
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
                String pageText = deepSeekMedicineClient.ocr(bytes, resolveFileName(file, i));
                if (pageText == null || pageText.isBlank()) {
                    log.warn("第 {} 张图 OCR 为空，跳过", i + 1);
                    continue;
                }
                okCount++;
                // 分隔标记使用有效识别张数序号，便于文本模型区分多张照片来源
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
                throw new BizException(IMAGE_RECOGNIZE_FAILED);
            }
        }

        if (ocrMerged.length() == 0) {
            throw new BizException(OCR_TEXT_UNRECOGNIZED);
        }

        // 3) 文本模型按固定字段整理成 JSON 并落库
        Medicine medicine = deepSeekMedicineClient.structureParse(ocrMerged.toString());
        medicine.setLastScanAt(LocalDateTime.now());
        medicine.setCreatedAt(LocalDateTime.now());
        medicine.setUpdatedAt(LocalDateTime.now());
        // 仅写入用户扫药档案 medicines；药品库 medicine_library 改由管理端维护，用户侧只读
        medicineMapper.insert(medicine);

        // 识别成功后才计次；首次写入计数时补充 TTL（小时），避免计数键永久残留
        redisUtil.increment(countKey);
        if (count == null) {
            long ttlHours = Math.max(1, aiProperties.getRecognizeRateTtlHours());
            redisUtil.expire(countKey, ttlHours, TimeUnit.HOURS);
        }

        return MedicineConverter.fromEntity(medicine);
    }

    /**
     * {@inheritDoc}
     * <p>实现：直接委托 {@link MinioUtil#uploadScan} 上传至扫药目录并返回访问 URL，不写数据库。</p>
     * @throws BizException 文件为空或存储上传失败时由工具类抛出
     */
    @Override
    public String uploadImage(String userId, MultipartFile file) {
        return minioUtil.uploadScan(file, userId);
    }

    /**
     * {@inheritDoc}
     * <p>实现：内部加载实体（不存在时抛业务异常）后转换为出参。</p>
     * @throws BizException 药档不存在时抛出
     */
    @Override
    public MedicineResponse getById(Long id) {
        return MedicineConverter.fromEntity(getEntityById(id));
    }

    /**
     * {@inheritDoc}
     * <p>实现：按商品名 tradeName 精确匹配并限制取 1 条，不保证按时间排序；未命中返回转换后的空值。</p>
     */
    @Override
    public MedicineResponse getByName(String name) {
        Medicine medicine = medicineMapper.selectOne(
                new LambdaQueryWrapper<Medicine>()
                        .eq(Medicine::getTradeName, name)
                        .last("LIMIT 1"));
        return MedicineConverter.fromEntity(medicine);
    }

    /**
     * {@inheritDoc}
     * <p>实现：按主键直查数据库，不做缓存。</p>
     * @throws BizException 记录不存在时抛出 {@code MEDICINE_NOT_FOUND}
     */
    @Override
    public Medicine getEntityById(Long id) {
        Medicine medicine = medicineMapper.selectById(id);
        if (medicine == null) {
            throw new BizException(MEDICINE_NOT_FOUND);
        }
        return medicine;
    }

    /**
     * {@inheritDoc}
     * <p>实现：强制以当前时间覆盖创建与更新时间后插入 medicines。</p>
     */
    @Override
    public Medicine create(Medicine medicine) {
        LocalDateTime now = LocalDateTime.now();
        medicine.setCreatedAt(now);
        medicine.setUpdatedAt(now);
        medicineMapper.insert(medicine);
        return medicine;
    }

    /**
     * {@inheritDoc}
     * <p>实现：先校验药档存在；商品名优先取 tradeName、为空时回落 name，其余业务字段按请求全量覆盖并刷新 updatedAt。</p>
     * @throws BizException 药档不存在时抛出
     */
    @Override
    public void update(Long id, UpdateMedicineRequest request) {
        Medicine existing = getEntityById(id);
        existing.setTradeName(request.getTradeName() != null ? request.getTradeName() : request.getName());
        existing.setGenericName(request.getGenericName());
        existing.setIndication(request.getIndication());
        existing.setDosageSummary(request.getDosageSummary());
        existing.setIsQuantifiable(request.getIsQuantifiable());
        existing.setDoseText(request.getDoseText());
        existing.setTotalAmountText(request.getTotalAmountText());
        existing.setUsageMethod(request.getUsageMethod());
        existing.setDailyFrequency(request.getDailyFrequency());
        existing.setMealTiming(request.getMealTiming());
        existing.setSuggestedSlots(request.getSuggestedSlots());
        existing.setWarnings(request.getWarnings());
        existing.setContraindications(request.getContraindications());
        existing.setManufacturer(request.getManufacturer());
        existing.setApprovalNumber(request.getApprovalNumber());
        existing.setCategory(request.getCategory());
        existing.setIsNationalDrug(request.getIsNationalDrug());
        existing.setProductionBatch(request.getProductionBatch());
        existing.setProductionDate(request.getProductionDate());
        existing.setExpiryDate(request.getExpiryDate());
        existing.setUpdatedAt(LocalDateTime.now());
        medicineMapper.updateById(existing);
    }

    /**
     * {@inheritDoc}
     * <p>实现：要求实体携带 id 且记录存在，仅同步指定业务字段并刷新 updatedAt，保留原创建时间与扫药时间。</p>
     * @throws BizException id 为空（{@code MEDICINE_ID_REQUIRED}）或药档不存在时抛出
     */
    @Override
    public void updateEntity(Medicine medicine) {
        if (medicine.getId() == null) {
            throw new BizException(MEDICINE_ID_REQUIRED);
        }
        Medicine existing = getEntityById(medicine.getId());
        existing.setTradeName(medicine.getTradeName());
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
        existing.setGenericName(medicine.getGenericName());
        existing.setManufacturer(medicine.getManufacturer());
        existing.setApprovalNumber(medicine.getApprovalNumber());
        existing.setCategory(medicine.getCategory());
        existing.setIsNationalDrug(medicine.getIsNationalDrug());
        existing.setProductionBatch(medicine.getProductionBatch());
        existing.setProductionDate(medicine.getProductionDate());
        existing.setExpiryDate(medicine.getExpiryDate());
        existing.setUpdatedAt(LocalDateTime.now());
        medicineMapper.updateById(existing);
    }

    /**
     * {@inheritDoc}
     * <p>实现：记录已不存在时按幂等成功处理；仍被任一用户药箱条目引用时拒绝删除，否则物理删除 medicines 记录。</p>
     * @throws BizException medicineId 为空、或被用户药箱引用（{@code SCAN_ARCHIVE_REFERENCED}）时抛出
     */
    @Override
    public void discard(Long medicineId) {
        if (medicineId == null) {
            throw new BizException(MEDICINE_ID_REQUIRED);
        }
        Medicine existing = medicineMapper.selectById(medicineId);
        if (existing == null) {
            // 已不存在视为作废成功，便于客户端幂等返回
            return;
        }
        // 检查药箱引用，防止删除后药箱条目关联悬空
        Long refs = userMedicineMapper.selectCount(
                new LambdaQueryWrapper<UserMedicine>().eq(UserMedicine::getMedicineId, medicineId));
        if (refs != null && refs > 0) {
            throw new BizException(SCAN_ARCHIVE_REFERENCED);
        }
        medicineMapper.deleteById(medicineId);
    }

    /**
     * {@inheritDoc}
     * <p>实现：优先以通用名、否则以商品名拼接说明书检索词（截断至 128 字符）调用 DeepSeek 网页搜索；
     * 有搜索结果时再调用文本模型生成结构化修改建议，无结果时 suggestion 为 null。纯查询编排，不落库。</p>
     * @throws BizException AI 未配置、药档不存在、缺少可用于检索的名称或网页搜索失败时抛出
     */
    @Override
    public WebVerifyResponse webVerify(Long medicineId) {
        deepSeekMedicineClient.ensureConfigured();
        Medicine medicine = getEntityById(medicineId);
        String tradeName = medicine.getTradeName();
        String genericName = medicine.getGenericName();
        String searchName = genericName != null && !genericName.isBlank()
                ? genericName.trim()
                : (tradeName == null ? null : tradeName.trim());
        if (searchName == null || searchName.isEmpty()) {
            throw new BizException(MEDICINE_NAME_REQUIRED_FOR_VERIFY);
        }

        // 搜索词控制在 128 字符内（DeepSeek 限制）
        // 优先通用名检索，避免品牌词（如 999）过于宽泛导致搜到无关网页。
        String query = truncateQuery("药品 " + searchName + " 说明书 用法用量 适应症 注意事项 生产单位 批准文号", 128);
        List<WebSearchHitVO> hits = deepSeekMedicineClient.search(query, searchName);
        MedicineSuggestionVO suggestion = null;
        if (!hits.isEmpty()) {
            suggestion = deepSeekMedicineClient.suggestFromHits(tradeName, genericName, hits);
        }

        return WebVerifyResponse.builder()
                .query(query)
                .results(hits)
                .suggestion(suggestion)
                .build();
    }

    /**
     * 解析 OCR 上传文件名：优先使用原始文件名，缺失时按 MIME 类型回退为 png/webp/jpg 默认名。
     *
     * @param file  上传图片
     * @param index 图片序号（用于生成兜底文件名）
     * @return 非空文件名
     */
    private static String resolveFileName(MultipartFile file, int index) {
        String fileName = file.getOriginalFilename();
        if (fileName != null && !fileName.isBlank()) {
            return fileName;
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

    /**
     * 与 {@link DeepSeekMedicineClient} 截断逻辑相同语义的字符串裁剪，供编排层拼接搜索词。
     *
     * @param value    原始字符串，null 时返回空串
     * @param maxChars 最大保留字符数
     * @return 去首尾空白后长度不超过 maxChars 的字符串
     */
    private static String truncateQuery(String value, int maxChars) {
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
