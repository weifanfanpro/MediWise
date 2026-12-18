package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 药品名结构化索引，对应 {@code medicine_name_index}。 */
@Data
@TableName("medicine_name_index")
public class MedicineNameIndex {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long libraryId;
    private String name;
    private String nameType;
    private String normalizedName;
    private String tokens;
    private String pinyin;
    private String pinyinInitials;
    private LocalDateTime updatedAt;
}
