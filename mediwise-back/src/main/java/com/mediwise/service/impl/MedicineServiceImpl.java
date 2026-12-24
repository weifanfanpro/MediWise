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
 * {@inheritDoc}
 * <p>实现：扫药识别、MinIO 存图、联网复查与识别频率限制。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MedicineServiceImpl implements MedicineService {

    private final MedicineMapper medicineMapper;
    private final UserMedicineMapper userMedicineMapper;
    private final MinioUtil minioUtil;
    private final RedisUtil redisUtil;
    private final AiProperties aiProperties;
    private final DeepSeekMedicineClient deepSeekMedicineClient;

    @Override
    public MedicineResponse recognize(String userId, MultipartFile file) {
        return recognize(userId, new MultipartFile[]{file});
    }

    @Override
    public MedicineResponse recognize(String userId, MultipartFile[] files) {
        if (files == null || files.length == 0) {
            throw new BizException(MEDICINE_IMAGE_AT_LEAST_ONE);
        }
        int maxImages = Math.max(1, aiProperties.getRecognizeMaxImages());
        if (files.length > maxImages) {
            throw new BizException(String.format(MAX_UPLOAD_IMAGES_TEMPLATE, maxImages));
        }

        String countKey = REDIS_RATE_RECOGNIZE + userId;
        String count = redisUtil.get(countKey);
        int limit = Math.max(1, aiProperties.getRecognizeDailyLimit());
        if (count != null && Integer.parseInt(count) >= limit) {
            throw new BizException(RECOGNIZE_RATE_LIMIT);
        }

        deepSeekMedicineClient.ensureConfigured();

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
                String pageText = deepSeekMedicineClient.ocr(bytes, resolveFileName(file, i));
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

        redisUtil.increment(countKey);
        if (count == null) {
            long ttlHours = Math.max(1, aiProperties.getRecognizeRateTtlHours());
            redisUtil.expire(countKey, ttlHours, TimeUnit.HOURS);
        }

        return MedicineConverter.fromEntity(medicine);
    }

    @Override
    public String uploadImage(String userId, MultipartFile file) {
        return minioUtil.uploadScan(file, userId);
    }

    @Override
    public MedicineResponse getById(Long id) {
        return MedicineConverter.fromEntity(getEntityById(id));
    }

    @Override
    public MedicineResponse getByName(String name) {
        Medicine medicine = medicineMapper.selectOne(
                new LambdaQueryWrapper<Medicine>()
                        .eq(Medicine::getTradeName, name)
                        .last("LIMIT 1"));
        return MedicineConverter.fromEntity(medicine);
    }

    @Override
    public Medicine getEntityById(Long id) {
        Medicine medicine = medicineMapper.selectById(id);
        if (medicine == null) {
            throw new BizException(MEDICINE_NOT_FOUND);
        }
        return medicine;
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
        Long refs = userMedicineMapper.selectCount(
                new LambdaQueryWrapper<UserMedicine>().eq(UserMedicine::getMedicineId, medicineId));
        if (refs != null && refs > 0) {
            throw new BizException(SCAN_ARCHIVE_REFERENCED);
        }
        medicineMapper.deleteById(medicineId);
    }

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

    /** 与 DeepSeekMedicineClient#truncate 相同语义，供编排层拼搜索词。 */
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
