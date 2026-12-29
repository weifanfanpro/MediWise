package com.mediwise.common.converter;

import com.mediwise.dto.response.MedicineResponse;
import com.mediwise.entity.Medicine;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * {@link Medicine} 与 API DTO 转换。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public final class MedicineConverter {

    /** 工具类禁止实例化。 */
    private MedicineConverter() {
    }

    /**
     * 实体转 App 出参。
     *
     * @param entity 药品实体，可为 null
     * @return 出参，entity 为 null 时返回 null
     */
    public static MedicineResponse fromEntity(Medicine entity) {
        if (entity == null) {
            return null;
        }
        MedicineResponse dto = new MedicineResponse();
        dto.setId(entity.getId());
        dto.setTradeName(entity.getTradeName());
        dto.setGenericName(entity.getGenericName());
        dto.setName(entity.getTradeName());
        dto.setIndication(entity.getIndication());
        dto.setDosageSummary(entity.getDosageSummary());
        dto.setIsQuantifiable(entity.getIsQuantifiable());
        dto.setDoseText(entity.getDoseText());
        dto.setTotalAmountText(entity.getTotalAmountText());
        dto.setUsageMethod(entity.getUsageMethod());
        dto.setDailyFrequency(entity.getDailyFrequency());
        dto.setMealTiming(entity.getMealTiming());
        dto.setSuggestedSlots(entity.getSuggestedSlots());
        dto.setWarnings(entity.getWarnings());
        dto.setContraindications(entity.getContraindications());
        dto.setManufacturer(entity.getManufacturer());
        dto.setApprovalNumber(entity.getApprovalNumber());
        dto.setCategory(entity.getCategory());
        dto.setIsNationalDrug(entity.getIsNationalDrug());
        dto.setProductionBatch(entity.getProductionBatch());
        dto.setProductionDate(entity.getProductionDate());
        dto.setExpiryDate(entity.getExpiryDate());
        dto.setLastScanAt(entity.getLastScanAt());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        return dto;
    }

    /**
     * 批量转换。
     *
     * @param entities 实体列表
     * @return DTO 列表，入参为 null 时返回空列表
     */
    public static List<MedicineResponse> fromEntities(List<Medicine> entities) {
        if (entities == null || entities.isEmpty()) {
            return Collections.emptyList();
        }
        return entities.stream().map(MedicineConverter::fromEntity).collect(Collectors.toList());
    }
}
