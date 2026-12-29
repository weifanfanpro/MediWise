package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 平台维护的公共药品库，对应表 {@code medicine_library}，供搜索、导药箱与 AI 药品检索直读。
 * <p>{@code status} 为历史向量知识库同步标记，仅作兼容保留，不作为药品上下架或检索过滤开关。</p>
 *
 * @author mediwise
 * @date 2026/12/11
 */
@Data
@TableName("medicine_library")
public class MedicineLibrary {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 药品商品名称（必填，保存与导入时强校验） */
    private String tradeName;

    /** 药品通用名称；未填写时存空串 */
    private String genericName;

    /** 药品批准文号（保存与导入必填），用于强制推断 category 与 isNationalDrug */
    private String approvalNumber;

    /** 生产单位/厂家名称；未填写时通常为空串 */
    private String manufacturer;

    /** 适应症或功效文本；可为 null */
    private String indication;

    /** 用法用量摘要文本；可为 null */
    private String dosageSummary;

    /** 建议每日用药次数；未填写时可为 null */
    private Integer dailyFrequency;

    /** 单次用量描述，如“一次1片”；可为 null */
    private String doseText;

    /** 单包装总量描述（如“24粒”），加入药箱时可作为初始剩余量；可为 null */
    private String totalAmountText;

    /** 用药方式：oral 口服、topical 外用、eye 滴眼、nose 滴鼻、inhalation 吸入、injection 注射、other 其他；可为 null */
    private String usageMethod;

    /** 能否量化余量：true 可量化扣减，false/null 不可或未指定（默认 false，保存时 null 归一为 false） */
    private Boolean isQuantifiable;

    /** 餐时关系：none 无特殊要求 / before 饭前 / after 饭后 / empty 空腹；可为 null */
    private String mealTiming;

    /** 建议使用时段（如 morning、noon、evening，多个时段常以英文逗号分隔）；可为 null */
    private String suggestedSlots;

    /** 注意事项文本；可为 null */
    private String warnings;

    /** 禁忌说明文本；可为 null */
    private String contraindications;

    /** 药品分类，由批准文号字母强制推断（如化学药品、中成药、生物制品等），无法识别时归为“其他” */
    private String category;

    /** 是否国药准字药品（批准文号含“国药准字”为 true），保存时强制推断，默认 0/false */
    private Boolean isNationalDrug;

    /** 药品图片 URL（MinIO 公开访问地址）；未上传时为 null */
    private String imageUrl;

    /**
     * 历史向量知识库同步标记：in_kb 已同步 / not_in_kb 未同步，默认 not_in_kb。
     * 由知识库标记操作维护；当前药品检索与咨询直读本表，不依据该字段过滤，也不作上下架开关。
     */
    private String status;

    /** 入库创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 资料最近更新时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime updatedAt;
}
