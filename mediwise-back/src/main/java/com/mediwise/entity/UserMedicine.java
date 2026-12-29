package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户药箱条目，对应表 {@code user_medicines}；可关联 {@link Medicine} 档案，也可由家人代添加草稿直接激活生成。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("user_medicines")
public class UserMedicine {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 药箱归属（服药）用户 id；家人查看/代管时与实际操作人分离 */
    private String ownerUserId;

    /** 添加或最近操作的用户 id：本人添加时等于 ownerUserId，家人代添加激活时保留原代添加人；历史数据可为 null */
    private String actorUserId;

    /** 关联的药品档案 id（{@code medicines.id}）；家人代添加直接生成或手动条目未关联档案时为 null */
    private Long medicineId;

    /** 药品名称冗余/快照（展示主字段），避免依赖档案表联查 */
    private String name;

    /** 用药规则摘要（如“每日3次，时间：08:00/12:00/18:00”或用户备注）；可为 null */
    private String rule;

    /** 是否按剩余量管理并在打卡时扣减：true 是 / false 否；为 true 且 totalAmountText 非空时才执行扣减 */
    private Boolean isQuantifiable;

    /** 单次用量描述（如“1片”），可为空串或 null */
    private String doseText;

    /** 当前剩余数量描述（如“24粒”，带数量与单位文本）；打卡按数值解析后扣减并回写，null 表示未记录余量 */
    private String totalAmountText;

    /** 加入药箱时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 最近修改时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss），编辑资料或打卡扣余量时刷新 */
    private LocalDateTime updatedAt;
}
