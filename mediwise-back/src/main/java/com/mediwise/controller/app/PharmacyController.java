package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.service.PharmacyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/app/pharmacy")
@RequiredArgsConstructor
public class PharmacyController {

    private final PharmacyService pharmacyService;

    @PostMapping("/nearby")
    public R<List<Map<String, Object>>> nearby(@RequestParam double lat,
                                                @RequestParam double lng,
                                                @RequestParam(defaultValue = "3000") int radius) {
        return R.ok(pharmacyService.nearby(lat, lng, radius));
    }
}
