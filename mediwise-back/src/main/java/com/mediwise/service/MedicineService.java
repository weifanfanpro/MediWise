package com.mediwise.service;

import com.mediwise.dto.request.UpdateMedicineRequest;
import com.mediwise.dto.response.MedicineResponse;
import com.mediwise.dto.response.WebVerifyResponse;
import com.mediwise.entity.Medicine;
import org.springframework.web.multipart.MultipartFile;

/**
 * 药品档案服务：扫药识别、联网说明书复查与用户药档维护。
 * <p>用户扫药/手动录入的档案落在 {@code medicines} 表（全局共享一份档案供药箱条目通过 {@code medicineId} 引用），
 * 与公共资料库 {@code medicine_library} 分离。本服务查询与更新方法大多不带 userId，数据归属隔离依赖药箱层校验。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface MedicineService {

    /**
     * 单张药盒/说明书图片识别并落库（兼容旧客户端入口）。
     * <p>包装为单元素数组后委托 {@link #recognize(String, MultipartFile[])}，共享同一套图片数上限、每日频率限制与 MinIO + OCR 流程。</p>
     *
     * @param userId 当前登录用户主键（用于频率限制计数与 MinIO 目录归属）
     * @param file   药盒或说明书图片文件
     * @return 识别结构化后并落库 {@code medicines} 的药档出参
     * @throws com.mediwise.common.exception.BizException 未传图片/图片数超限、达到每日识别限额、AI 未配置、OCR 全文为空或模型/上传异常时抛出
     */
    MedicineResponse recognize(String userId, MultipartFile file);

    /**
     * 多张图片一并识别并合并生成一份药品档案，写入 {@code medicines} 表（不写公共药品库）。
     * <p>流程：校验图片数量（1 至配置上限 {@code recognizeMaxImages}）与 Redis 每日限额（键 {@code rate:recognize:{userId}}）→ 确认 DeepSeek 已配置 →
     * 跳过 null/空文件，逐张上传 MinIO 并调用 OCR，按有效页顺序合并文本（全空则报错）→ 调用模型结构化解析 JSON → 插入 {@code medicines} → 递增 Redis 识别计数（首次写入设 TTL）。
     * 仅识别成功后才计次；单张处理抛出非业务异常会中断整批并转为识别失败（此前已上传的 MinIO 图片不自动清理）。</p>
     *
     * @param userId 当前登录用户主键
     * @param files  药盒/说明书照片数组，数量须在 1 至配置上限之间（空文件元素会被跳过）
     * @return 识别并落库后的药档出参
     * @throws com.mediwise.common.exception.BizException 图片数组为 null 或长度为 0、超过单次张数上限、触发每日识别限额（{@code RECOGNIZE_RATE_LIMIT}）、AI 未配置、全部 OCR 结果为空（{@code OCR_TEXT_UNRECOGNIZED}）或图片上传/OCR/结构化处理异常（{@code IMAGE_RECOGNIZE_FAILED}）时抛出
     */
    MedicineResponse recognize(String userId, MultipartFile[] files);

    /**
     * 仅上传扫药图片到 MinIO 扫药目录并返回可访问 URL，不触发 OCR、不写任何数据库表、不占识别次数。
     *
     * @param userId 当前登录用户主键（用于 MinIO 存储目录归属）
     * @param file   图片文件
     * @return 上传后的图片可访问 URL
     * @throws com.mediwise.common.exception.BizException 文件为空或 MinIO 存储上传失败时由 {@code MinioUtil} 抛出
     */
    String uploadImage(String userId, MultipartFile file);

    /**
     * 按自增主键查询药品档案（API 出参），不校验当前用户归属。
     *
     * @param id 药品档案自增主键（medicines.id）
     * @return 药档出参（非 null）
     * @throws com.mediwise.common.exception.BizException 药档记录不存在（{@code MEDICINE_NOT_FOUND}）时抛出
     */
    MedicineResponse getById(Long id);

    /**
     * 按商品名称精确查询药品档案：以 {@code tradeName} 精确匹配并附加 {@code LIMIT 1}。
     * <p>注意：SQL 未指定 ORDER BY，因此返回的是数据库匹配到的首条记录，<b>不保证一定是最近创建的那条</b>；无记录时不抛异常。</p>
     *
     * @param name 药品商品名称（精确匹配 {@code trade_name}，区分数据库 collation 大小写规则）
     * @return 匹配到的药档出参；未查到匹配记录时返回 null
     */
    MedicineResponse getByName(String name);

    /**
     * 内部模块按自增主键加载药品实体（如组装药箱详情 VO），不做缓存也不做归属校验。
     *
     * @param id 药品档案自增主键
     * @return 药品数据库实体（非 null）
     * @throws com.mediwise.common.exception.BizException 记录不存在（{@code MEDICINE_NOT_FOUND}）时抛出
     */
    Medicine getEntityById(Long id);

    /**
     * 内部模块手动创建药品档案：强制将创建时间与更新时间覆盖为当前时间后插入 {@code medicines} 表。
     * <p>返回原入参对象引用（已回填自增 id 与时间戳），入参中预设的 createdAt/updatedAt 会被覆盖。</p>
     *
     * @param medicine 已填好业务字段的实体（id 由数据库自增，createdAt/updatedAt 由本方法写入）
     * @return 已落库并回填主键的同一药品实体对象
     */
    Medicine create(Medicine medicine);

    /**
     * 按请求体更新药品档案业务字段（对应 HTTP PUT 全量语义）：除商品名外的可更新字段按请求值全量覆盖（含 null）。
     * <p>商品名 {@code tradeName} 优先取 {@code request.tradeName}，为 null 时回落为 {@code request.name}；同时刷新 {@code updatedAt}，保留原创建时间。</p>
     *
     * @param id      药品档案自增主键（路径参数）
     * @param request 待更新的药档业务字段（注意未传字段会被覆盖为 null，而非保持不变）
     * @throws com.mediwise.common.exception.BizException 药档不存在（{@code MEDICINE_NOT_FOUND}）时抛出
     */
    void update(Long id, UpdateMedicineRequest request);

    /**
     * 内部模块按实体同步更新药档指定业务字段（如药箱条目修改时同步药档）。
     * <p>仅更新方法内列出的药档字段并刷新 {@code updatedAt}，保留原创建时间与最后扫药时间；要求记录已存在。</p>
     *
     * @param medicine 待更新实体：{@code id} 必须非空且对应记录存在，其余业务字段为待写入值（为 null 也会覆盖原值）
     * @throws com.mediwise.common.exception.BizException {@code id} 为空（{@code MEDICINE_ID_REQUIRED}）或对应药档不存在（{@code MEDICINE_NOT_FOUND}）时抛出
     */
    void updateEntity(Medicine medicine);

    /**
     * 联网复查说明书与用药建议：优先取通用名、为空时取商品名拼接说明书检索词（截断至 128 字符），调用 DeepSeek 网页搜索。
     * <p>有搜索结果时继续调用文本模型整理结构化修改建议 {@code suggestion}；无搜索结果时 {@code suggestion} 为 null。
     * 纯外部模型查询编排，<b>不修改、不回写数据库中的药档</b>。</p>
     *
     * @param medicineId 已落库的药品档案主键（medicines.id）
     * @return 检索词 {@code query}、网页搜索结果 {@code results} 及可空结构化建议 {@code suggestion}
     * @throws com.mediwise.common.exception.BizException DeepSeek 未配置、药档不存在（{@code MEDICINE_NOT_FOUND}）、通用名与商品名均为空无法检索（{@code MEDICINE_NAME_REQUIRED_FOR_VERIFY}）或网页搜索/摘要模型调用失败时抛出
     */
    WebVerifyResponse webVerify(Long medicineId);

    /**
     * 作废扫药识别结果：物理删除尚未被任何药箱条目引用的 {@code medicines} 档案。
     * <p>幂等语义：记录已不存在时视为作废成功直接返回；仍被任一 {@code user_medicines} 记录通过 {@code medicineId} 引用时拒绝删除以防悬空引用。</p>
     *
     * @param medicineId 扫药落库后的药品档案主键（medicines.id），不可为 null
     * @throws com.mediwise.common.exception.BizException {@code medicineId} 为 null（{@code MEDICINE_ID_REQUIRED}）或药档已被用户药箱引用（{@code SCAN_ARCHIVE_REFERENCED}）时抛出
     */
    void discard(Long medicineId);
}
