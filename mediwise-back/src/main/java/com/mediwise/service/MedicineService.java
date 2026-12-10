package com.mediwise.service;

import com.mediwise.dto.request.UpdateMedicineRequest;
import com.mediwise.dto.response.MedicineResponse;
import com.mediwise.dto.response.WebVerifyResponse;
import com.mediwise.entity.Medicine;
import org.springframework.web.multipart.MultipartFile;

/**
 * 药品档案（扫药识别、联网复查、药档维护）服务。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface MedicineService {

    /**
     * 单图识别（兼容旧客户端）。
     *
     * @param userId 当前用户
     * @param file   药盒图片
     * @return 识别并落库后的药档
     */
    MedicineResponse recognize(String userId, MultipartFile file);

    /**
     * 多图一并识别并落库。
     *
     * @param userId 当前用户
     * @param files  1～6 张药盒 / 说明书照片
     * @return 药档出参
     */
    MedicineResponse recognize(String userId, MultipartFile[] files);

    /**
     * 上传扫药图片，返回可访问 URL。
     *
     * @param userId 当前用户
     * @param file   图片
     * @return 存储地址
     */
    String uploadImage(String userId, MultipartFile file);

    /**
     * 按主键查询药档（API 出参）。
     *
     * @param id 药档 id
     * @return 药档出参
     */
    MedicineResponse getById(Long id);

    /**
     * 按名称查询最近一条药档。
     *
     * @param name 药品名称
     * @return 药档出参，可能为 null
     */
    MedicineResponse getByName(String name);

    /**
     * 内部模块按主键加载实体（如组装药箱详情 VO）。
     *
     * @param id 药档 id
     * @return 药品实体
     */
    Medicine getEntityById(Long id);

    /**
     * 手动创建药品档案。
     *
     * @param medicine 已填好业务字段的实体（id/时间戳由本方法写入）
     * @return 落库后的药品记录
     */
    Medicine create(Medicine medicine);

    /**
     * 按请求体更新药档业务字段（HTTP PUT）。
     *
     * @param id      路径主键
     * @param request 可更新字段
     */
    void update(Long id, UpdateMedicineRequest request);

    /**
     * 内部模块按实体更新药档（如药箱同步药档）。
     *
     * @param medicine 必须带 id，其余为待写入字段
     */
    void updateEntity(Medicine medicine);

    /**
     * 联网复查：DeepSeek 网页搜索 + 可选结构化建议。
     *
     * @param medicineId 扫药落库后的 medicines.id
     * @return 搜索结果与建议
     */
    WebVerifyResponse webVerify(Long medicineId);

    /**
     * 作废扫药结果：删除尚未入箱引用的 medicines 档案。
     *
     * @param medicineId 扫药落库后的 medicines.id
     */
    void discard(Long medicineId);
}