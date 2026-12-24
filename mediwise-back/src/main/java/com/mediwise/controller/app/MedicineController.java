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
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/medicine")
@RequiredArgsConstructor
public class MedicineController {

    private final MedicineService medicineService;

    /**
     * 药品识别。
     * <p>
     * 优先读取 {@code files} 多图；若未传则回落单图 {@code file}，兼容旧客户端。
     *
     * @param request 当前请求
     * @param files   多图
     * @param file    单图
     * @return 识别并落库后的药档
     */
    @PostMapping("/recognize")
    public R<MedicineResponse> recognize(HttpServletRequest request,
                                         @RequestParam(value = "files", required = false) MultipartFile[] files,
                                         @RequestParam(value = "file", required = false) MultipartFile file) {
        String userId = CurrentUser.id(request);
        MultipartFile[] payload = files;
        if (payload == null || payload.length == 0) {
            if (file == null || file.isEmpty()) {
                throw new BizException(MEDICINE_IMAGE_REQUIRED);
            }
            payload = new MultipartFile[]{file};
        }
        return R.ok(medicineService.recognize(userId, payload));
    }

    /**
     * 上传扫药图片。
     *
     * @param request 当前请求
     * @param file    图片文件
     * @return 图片 URL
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
     * 按主键查询药档。
     *
     * @param id 药档 id
     * @return 药档出参
     */
    @GetMapping("/{id}")
    public R<MedicineResponse> getById(@PathVariable Long id) {
        return R.ok(medicineService.getById(id));
    }

    /**
     * 联网复查：按药名调用 DeepSeek 网页搜索，并给出可选用的字段建议。
     *
     * @param id 药档 id
     * @return 搜索结果与建议
     */
    @PostMapping("/{id}/web-verify")
    public R<WebVerifyResponse> webVerify(@PathVariable Long id) {
        return R.ok(medicineService.webVerify(id));
    }

    /**
     * 用户采用联网建议后，回写 medicines 档案（不入公共药品库）。
     *
     * @param id      药档 id
     * @param body    可更新业务字段
     * @return 更新后的药档
     */
    @PutMapping("/{id}")
    public R<MedicineResponse> update(@PathVariable Long id, @RequestBody UpdateMedicineRequest body) {
        medicineService.update(id, body);
        return R.ok(medicineService.getById(id));
    }

    /**
     * 作废扫药结果：删除尚未入箱的 medicines 档案。
     * 使用 POST 避免部分环境对 DELETE 路由未热更新时落到「系统繁忙」。
     *
     * @param id 药档 id
     * @return 空响应
     */
    @PostMapping("/{id}/discard")
    public R<Void> discard(@PathVariable Long id) {
        medicineService.discard(id);
        return R.ok();
    }

    /**
     * 按名称查询药档。
     *
     * @param name 药品名称
     * @return 药档出参
     */
    @GetMapping("/by-name")
    public R<MedicineResponse> getByName(@RequestParam String name) {
        return R.ok(medicineService.getByName(name));
    }
}