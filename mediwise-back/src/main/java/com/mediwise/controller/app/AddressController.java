package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.dto.request.SaveAddressRequest;
import com.mediwise.entity.UserShippingAddress;
import com.mediwise.service.AddressService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/app/address")
@RequiredArgsConstructor
public class AddressController {

    private final AddressService addressService;

    @GetMapping("/list")
    public R<List<UserShippingAddress>> list(HttpServletRequest request) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(addressService.list(userId));
    }

    @GetMapping("/default")
    public R<UserShippingAddress> getDefault(HttpServletRequest request) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(addressService.getDefault(userId));
    }

    @PostMapping
    public R<Void> save(HttpServletRequest request, @Valid @RequestBody SaveAddressRequest addressRequest) {
        String userId = (String) request.getAttribute("userId");
        addressService.save(userId, addressRequest);
        return R.ok();
    }

    @PutMapping("/{addressId}/default")
    public R<Void> setDefault(HttpServletRequest request, @PathVariable String addressId) {
        String userId = (String) request.getAttribute("userId");
        addressService.setDefault(userId, addressId);
        return R.ok();
    }

    @DeleteMapping("/{addressId}")
    public R<Void> delete(HttpServletRequest request, @PathVariable String addressId) {
        String userId = (String) request.getAttribute("userId");
        addressService.delete(userId, addressId);
        return R.ok();
    }
}
