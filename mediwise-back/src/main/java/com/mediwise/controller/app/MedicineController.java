package com.mediwise.controller.app;

import com.mediwise.common.exception.BizException;
import com.mediwise.common.result.R;
import com.mediwise.dto.response.WebVerifyResponse;
import com.mediwise.entity.Medicine;
import com.mediwise.service.MedicineService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/app/medicine")
@RequiredArgsConstructor
public class MedicineController {

    private final MedicineService medicineService;

    /**
     * 药品识别。
     * <p>
     * 优先读取 {@code files} 多图；若未传则回落单图 {@code file}，兼容旧客户端。
     */
    @PostMapping("/recognize")
    public R<Medicine> recognize(HttpServletRequest request,
                                 @RequestParam(value = "files", required = false) MultipartFile[] files,
                                 @RequestParam(value = "file", required = false) MultipartFile file) {
        String userId = (String) request.getAttribute("userId");
        MultipartFile[] payload = files;
        if (payload == null || payload.length == 0) {
            if (file == null || file.isEmpty()) {
                throw new BizException("请上传药品图片");
            }
            payload = new MultipartFile[]{file};
        }
        return R.ok(medicineService.recognize(userId, payload));
    }

    @PostMapping("/recognize/upload")
    public R<Map<String, String>> upload(HttpServletRequest request, @RequestParam("file") MultipartFile file) {
        String userId = (String) request.getAttribute("userId");
        String url = medicineService.uploadImage(userId, file);
        Map<String, String> data = new HashMap<>();
        data.put("url", url);
        return R.ok(data);
    }

    @GetMapping("/{id}")
    public R<Medicine> getById(@PathVariable Long id) {
        return R.ok(medicineService.getById(id));
    }

    /**
     * 联网复查：按药名调用 DeepSeek 网页搜索，并给出可选用的字段建议。
     */
    @PostMapping("/{id}/web-verify")
    public R<WebVerifyResponse> webVerify(@PathVariable Long id) {
        return R.ok(medicineService.webVerify(id));
    }

    /**
     * 用户采用联网建议后，回写 medicines 档案（不入公共药品库）。
     */
    @PutMapping("/{id}")
    public R<Medicine> update(@PathVariable Long id, @RequestBody Medicine body) {
        body.setId(id);
        medicineService.update(body);
        return R.ok(medicineService.getById(id));
    }

    /**
     * 作废扫药结果：删除尚未入箱的 medicines 档案。
     * 使用 POST 避免部分环境对 DELETE 路由未热更新时落到「系统繁忙」。
     */
    @PostMapping("/{id}/discard")
    public R<Void> discard(@PathVariable Long id) {
        medicineService.discard(id);
        return R.ok();
    }

    @GetMapping("/by-name")
    public R<Medicine> getByName(@RequestParam String name) {
        return R.ok(medicineService.getByName(name));
    }
}
