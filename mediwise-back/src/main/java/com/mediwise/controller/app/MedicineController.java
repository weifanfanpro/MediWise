package com.mediwise.controller.app;

import com.mediwise.common.exception.BizException;
import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.dto.request.UpdateMedicineRequest;
import com.mediwise.dto.response.MedicineResponse;
import com.mediwise.dto.response.WebVerifyResponse;
import com.mediwise.service.MedicineService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * App 端药品识别与药档维护接口，前缀 {@code /api/app/medicine}。
 * <p>需登录态（JWT 拦截器）。操作对象为 {@code medicines} 扫药/个人药档，与公共 {@code medicine_library} 药品库分离。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/medicine")
@RequiredArgsConstructor
public class MedicineController {

    /** 药品识别、联网复查与药档维护服务 */
    private final MedicineService medicineService;

    /**
     * 药品识别（AI 识别药盒/说明书图片并落库生成药档）。
     * <p>
     * 优先读取 {@code files} 多图（支持 1～6 张）；若未传则回落单图 {@code file}，兼容旧客户端。
     *
     * @param request 当前请求（用于获取登录用户 ID）
     * @param files   表单文件参数 {@code files}：多图（可选，优先使用）
     * @param file    表单文件参数 {@code file}：单图（可选，兼容参数）
     * @return 识别并落库后的药档
     * @throws BizException 两种参数均未提供有效图片，或图片识别服务调用失败时抛出
     */
    @PostMapping("/recognize")
    public R<MedicineResponse> recognize(HttpServletRequest request,
                                         @RequestParam(value = "files", required = false) MultipartFile[] files,
                                         @RequestParam(value = "file", required = false) MultipartFile file) {
        String userId = CurrentUser.id(request);
        MultipartFile[] payload = files;
        // 兼容旧版单图参数：多图未传时才检查单图，两者皆空直接报参数异常
        if (payload == null || payload.length == 0) {
            if (file == null || file.isEmpty()) {
                throw new BizException(MEDICINE_IMAGE_REQUIRED);
            }
            payload = new MultipartFile[]{file};
        }
        return R.ok(medicineService.recognize(userId, payload));
    }

    /**
     * 上传扫药图片（仅上传存储到对象存储，不触发 AI 识别）。
     *
     * @param request 当前请求
     * @param file    表单文件参数 {@code file}：图片文件
     * @return {@code data} 含 {@code url}（图片访问 URL）
     */
    @PostMapping("/recognize/upload")
    public R<Map<String, String>> upload(HttpServletRequest request, @RequestParam("file") MultipartFile file) {
        String userId = CurrentUser.id(request);
        String url = medicineService.uploadImage(userId, file);
        Map<String, String> data = new HashMap<>();
        data.put("url", url);
        return R.ok(data);
    }

    /**
     * 按主键查询药档（Service 按主键直查，未额外做归属用户过滤）。
     *
     * @param id 路径参数：药档主键 {@code medicines.id}
     * @return 药档出参
     * @throws BizException 药档不存在时抛出
     */
    @GetMapping("/{id}")
    public R<MedicineResponse> getById(@PathVariable Long id) {
        return R.ok(medicineService.getById(id));
    }

    /**
     * 联网复查：按药名（优先通用名）调用 DeepSeek 网页搜索，并给出可选用的字段建议（不自动落库）。
     *
     * @param id 路径参数：药档主键 {@code medicines.id}
     * @return 网页搜索结果命中列表与结构化字段建议
     * @throws BizException 药档不存在、药名为空或 DeepSeek 搜索未配置/调用异常时抛出
     */
    @PostMapping("/{id}/web-verify")
    public R<WebVerifyResponse> webVerify(@PathVariable Long id) {
        return R.ok(medicineService.webVerify(id));
    }

    /**
     * 用户采用联网建议（或手动编辑）后，回写 {@code medicines} 药档（不入公共药品库）。
     * <p>{@code tradeName} 为空时回落使用请求中的 {@code name} 字段。</p>
     *
     * @param id      路径参数：药档主键
     * @param body    请求体：可更新业务字段（商品名、通用名、适应症、用法用量、库存与频次等）
     * @return 更新后的药档最新出参
     * @throws BizException 药档不存在时抛出
     */
    @PutMapping("/{id}")
    public R<MedicineResponse> update(@PathVariable Long id, @RequestBody UpdateMedicineRequest body) {
        medicineService.update(id, body);
        return R.ok(medicineService.getById(id));
    }

    /**
     * 作废扫药结果：删除尚未被药箱引用的 {@code medicines} 档案（幂等：记录已不存在时直接视为成功）。
     * 使用 POST 避免部分环境对 DELETE 路由未热更新时落到「系统繁忙」。
     *
     * @param id 路径参数：药档主键
     * @return 空响应
     * @throws BizException 药档仍被药箱条目引用无法删除，或 id 为空时抛出
     */
    @PostMapping("/{id}/discard")
    public R<Void> discard(@PathVariable Long id) {
        medicineService.discard(id);
        return R.ok();
    }

    /**
     * 按商品名精确匹配查询药档（最多返回 1 条）。
     *
     * @param name 查询参数：药品商品名称（精确匹配 {@code trade_name}）
     * @return 匹配的药档出参；未找到时 {@code data} 为 null
     */
    @GetMapping("/by-name")
    public R<MedicineResponse> getByName(@RequestParam String name) {
        return R.ok(medicineService.getByName(name));
    }
}
