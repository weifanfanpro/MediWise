package com.mediwise.dto.request;

import lombok.Data;
import java.time.LocalDate;

/**
 * 更新药品档案业务字段请求（不含 id、时间戳；id 由路径参数写入）。
 * <p>字段未传（为 null）时 MyBatis-Plus {@code updateById} 默认不更新对应列，保持数据库原值；
 * 商品名特殊处理：优先取 {@code tradeName}，为 null 时取兼容字段 {@code name}。接口无 Bean Validation 注解，不强制非空。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class UpdateMedicineRequest {

    /** 药品商品名称（medicines.trade_name）；为 null 时回退取 {@link #name} */
    private String tradeName;

    /** 药品通用名称；为 null 时保持原值 */
    private String genericName;

    /** 兼容旧版 App 的药品名称；仅在 {@code tradeName} 为 null 时作为商品名写入 */
    private String name;

    /** 适应症 / 功效说明；可空 */
    private String indication;

    /** 用法用量摘要；可空 */
    private String dosageSummary;

    /** 是否可按总量扣减余量（用于余量估算与低库存判断）；可空 */
    private Boolean isQuantifiable;

    /** 单次剂量描述（如「每次 1 片」）；可空 */
    private String doseText;

    /** 总量描述（如「30片」）；可空 */
    private String totalAmountText;

    /** 给药途径 / 用法：{@code oral} 口服 / {@code topical} 外用 / {@code eye} 滴眼 / {@code nose} 滴鼻 / {@code inhalation} 吸入 / {@code injection} 注射 / {@code other} 其他；可空 */
    private String usageMethod;

    /** 每日服药次数，单位：次/日；可空 */
    private Integer dailyFrequency;

    /** 餐次关系：{@code none} 无要求 / {@code before} 餐前 / {@code after} 餐后 / {@code empty} 空腹；可空 */
    private String mealTiming;

    /** 建议服药时段文本（如 {@code 08:00,12:00,20:00}）；可空 */
    private String suggestedSlots;

    /** 注意事项；可空 */
    private String warnings;

    /** 禁忌；可空 */
    private String contraindications;

    /** 生产厂家 / 生产单位；可空 */
    private String manufacturer;

    /** 药品批准文号（如「国药准字Hxxxxxxxx」）；可空 */
    private String approvalNumber;

    /** 药品分类中文名（如「化学药品」「中成药」，通常按批准文号字母推断）；可空 */
    private String category;

    /** 是否国药（按批准文号是否含「国药准字」推断）；可空 */
    private Boolean isNationalDrug;

    /** 生产批号；可空 */
    private String productionBatch;

    /** 生产日期（格式 {@code yyyy-MM-dd}）；可空 */
    private LocalDate productionDate;

    /** 有效期至（格式 {@code yyyy-MM-dd}，包装未标注时可由生产日期与保质期推算）；可空 */
    private LocalDate expiryDate;
}
