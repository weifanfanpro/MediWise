package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 药品名结构化检索索引，对应表 {@code medicine_name_index}。
 * <p>覆盖商品名、通用名与去剂型变体，应用启动时全量清空重建，因此主键 id 不具备跨次重建稳定性。</p>
 *
 * @author mediwise
 * @date 2026/12/29
 */
@Data
@TableName("medicine_name_index")
public class MedicineNameIndex {
    /** 自增主键（索引重建后重新分配） */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联药品库主键，对应 {@link MedicineLibrary} 的主键 id */
    private Long libraryId;

    /** 索引的原始药品名称（去首尾空白后的商品名、通用名或去剂型变体） */
    private String name;

    /** 名称类型：trade 商品名 / generic 通用名 / variant 去剂型后的变体名 */
    private String nameType;

    /** 归一化名称：转小写并去除空白、标点及非中英文/数字字符，用于精确与包含匹配 */
    private String normalizedName;

    /** 归一化名称的 2～4 字符 n-gram 切分词，以单个英文空格分隔，用于模糊覆盖率评分 */
    private String tokens;

    /** 无声调全拼字符串（汉字按首读音转换，非汉字字母/数字转小写直接拼接，其余字符忽略），可为 null */
    private String pinyin;

    /** 拼音首字母缩写（汉字取拼音首字母、字母/数字转小写），用于英文简拼前缀检索，可为 null */
    private String pinyinInitials;

    /** 索引构建/更新时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss），默认数据库当前时间 */
    private LocalDateTime updatedAt;
}
