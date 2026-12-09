package com.mediwise.service;

import com.mediwise.entity.Medicine;
import org.springframework.web.multipart.MultipartFile;

public interface MedicineService {
    /** 单图识别（兼容旧客户端）。 */
    Medicine recognize(String userId, MultipartFile file);

    /**
     * 多图一并识别：DeepSeek OCR 抽字 → Chat Completions 整理为固定字段 JSON 并落库。
     *
     * @param files 1～6 张药盒 / 说明书照片
     */
    Medicine recognize(String userId, MultipartFile[] files);

    String uploadImage(String userId, MultipartFile file);
    Medicine getById(Long id);
    Medicine getByName(String name);

    /**
     * 手动创建药品档案（medicines）。
     * <p>不再写入公共药品库；药品库仅管理端维护，用户只读检索。</p>
     *
     * @param medicine 已填好业务字段的实体（id/时间戳由本方法写入）
     * @return 落库后的药品记录
     */
    Medicine create(Medicine medicine);

    /**
     * 更新药品档案业务字段。
     *
     * @param medicine 必须带 id，其余为待写入字段
     */
    void update(Medicine medicine);
}
