package com.mediwise.controller.app;

import com.mediwise.common.exception.BizException;
import com.mediwise.common.result.R;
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

    @GetMapping("/by-name")
    public R<Medicine> getByName(@RequestParam String name) {
        return R.ok(medicineService.getByName(name));
    }
}
