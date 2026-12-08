package com.mediwise.controller.app;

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

    @PostMapping("/recognize")
    public R<Medicine> recognize(HttpServletRequest request, @RequestParam("file") MultipartFile file) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(medicineService.recognize(userId, file));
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
