package com.mediwise.controller.admin;

import com.mediwise.common.exception.BizException;
import com.mediwise.common.result.R;
import com.mediwise.common.util.MinioUtil;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.service.MedicineLibraryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 管理端药品库维护。
 * <p>{@code status} 表示是否已进知识库（{@code in_kb} / {@code not_in_kb}），由知识库入库标记，不再提供上下架开关。</p>
 * <p>统一前缀 {@code /api/admin/medicine-library}。</p>
 *
 * @author mediwise
 * @date 2026/12/11
 */
@RestController
@RequestMapping("/api/admin/medicine-library")
@RequiredArgsConstructor
public class AdminMedicineLibraryController {

    /** 公共药品资料库维护与检索服务 */
    private final MedicineLibraryService medicineLibraryService;
    /** MinIO 对象存储工具，用于药品图片上传 */
    private final MinioUtil minioUtil;

    /**
     * 查询药品库全量列表。
     *
     * @return 药品库条目列表
     */
    @GetMapping("/list")
    public R<List<MedicineLibrary>> list() {
        return R.ok(medicineLibraryService.listAll());
    }

    /**
     * 新增或更新药品资料（按请求体是否携带 {@code id} 区分新增与更新）。
     *
     * @param body 药品实体：{@code tradeName}（商品名称）与 {@code approvalNumber}（批准文号）必填；分类、是否国药由批准文号推断；更新时不覆盖知识库入驻标记
     * @return 空成功响应
     * @throws BizException 商品名称或批准文号为空、更新目标不存在时抛出
     */
    @PostMapping
    public R<Void> save(@RequestBody MedicineLibrary body) {
        medicineLibraryService.save(body);
        return R.ok();
    }

    /**
     * 手动纠正「是否在知识库」标记（一般由知识入库自动写入）。
     *
     * @param id   路径参数：药品库主键
     * @param body 请求体：{@code inKb}（Boolean 或可解析为布尔值的字符串）
     * @return 空成功响应
     * @throws BizException 药品条目不存在时抛出
     */
    @PostMapping("/{id}/knowledge-flag")
    public R<Void> markKnowledge(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        // inKb 兼容布尔值与字符串两种传法，其余字符串统一按 Boolean.parseBoolean 语义处理
        Object raw = body.get("inKb");
        boolean inKb = raw instanceof Boolean ? (Boolean) raw : Boolean.parseBoolean(String.valueOf(raw));
        medicineLibraryService.markKnowledgeBase(id, inKb);
        return R.ok();
    }

    /**
     * 按主键删除药品库条目（不影响已生成的用户药箱记录）。
     *
     * @param id 路径参数：药品库主键
     * @return 空成功响应
     */
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        medicineLibraryService.delete(id);
        return R.ok();
    }

    /**
     * 上传药品图片（MinIO），返回可直接访问的 URL，随保存接口一并入库。
     *
     * @param file 表单文件参数 {@code file}：图片文件，MIME 类型须以 {@code image/} 开头且大小不超过 5MB
     * @return {@code data} 含 {@code url}（图片访问地址）
     * @throws BizException 文件为空、非图片类型或超过 5MB 时抛出
     */
    @PostMapping("/upload-image")
    public R<Map<String, String>> uploadImage(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(UPLOAD_IMAGE_SELECT_REQUIRED);
        }
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new BizException(IMAGE_FILE_ONLY);
        }
        if (file.getSize() > 5 * 1024 * 1024) {
            throw new BizException(IMAGE_SIZE_EXCEED_5MB);
        }
        return R.ok(Map.of("url", minioUtil.uploadMedicineImage(file)));
    }

    /**
     * Excel 批量导入药品库（支持 .xlsx / .xls，中文表头，商品名称必填；单行失败不影响其他行）。
     *
     * @param file 表单文件参数 {@code file}：Excel 文件
     * @return {@code data} 含 {@code success}（成功条数）、{@code failed}（失败条数）、{@code errors}（失败原因列表）
     * @throws BizException 文件为空或非 .xlsx/.xls 格式时抛出
     */
    @PostMapping("/import")
    public R<Map<String, Object>> importExcel(@RequestParam("file") MultipartFile file) {
        return R.ok(medicineLibraryService.importExcel(file));
    }

    /**
     * 下载 CSV 导入模板（带 UTF-8 BOM，Excel 直接打开不乱码）。
     *
     * @return 二进制响应体，Content-Disposition 指定文件名 {@code medicine-library-template.csv}，Content-Type 为 {@code text/csv; charset=UTF-8}
     */
    @GetMapping("/import-template")
    public ResponseEntity<byte[]> importTemplate() {
        String csv = "商品名称,通用名称,批准文号,生产单位,分类,是否国药,适应症,用法用量摘要,每日次数,单次用量,药品总量,用药方式,能否量化,餐时,建议使用时段,注意事项,禁忌\n"
                + "感康,复方氨酚烷胺片,国药准字H200xxxxx,示例药业,化学药品,是,感冒发热,口服一次1片一日3次,3,一次1片,24片,oral,能,after,\"morning,noon,evening\",过敏者慎用,对本品过敏者禁用\n";
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        // Excel 识别 UTF-8：加 BOM
        byte[] bom = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] out = new byte[bom.length + bytes.length];
        System.arraycopy(bom, 0, out, 0, bom.length);
        System.arraycopy(bytes, 0, out, bom.length, bytes.length);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=medicine-library-template.csv")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(out);
    }
}
