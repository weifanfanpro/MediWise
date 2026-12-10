package com.mediwise.controller.app;

/**
 * App 附近药店，前缀 {@code /api/app/pharmacy}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.mediwise.common.result.R;
import com.mediwise.config.MapProperties;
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
    private final MapProperties mapProperties;

    /**
     * 附近药店。radius 可选，未传时使用 mediwise.map.default-radius-meters。
     */
    @PostMapping("/nearby")
    public R<List<Map<String, Object>>> nearby(@RequestParam double lat,
                                                @RequestParam double lng,
                                                @RequestParam(required = false) Integer radius) {
        int r = radius != null && radius > 0
                ? radius
                : mapProperties.getDefaultRadiusMeters();
        return R.ok(pharmacyService.nearby(lat, lng, r));
    }
}