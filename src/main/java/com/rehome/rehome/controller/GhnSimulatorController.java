package com.rehome.rehome.controller;

import com.rehome.rehome.dto.request.SimulateGhnStatusRequest;
import com.rehome.rehome.dto.response.ApiResponse;
import com.rehome.rehome.dto.response.SimulateGhnStatusResponse;
import com.rehome.rehome.service.GhnSimulatorService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/**
 * Công cụ demo thay cho Postman: Moderator bấm nút trên web để "đóng vai GHN".
 * Tắt cờ {@code app.demo.ghn-simulator-enabled} (mặc định) thì bean này không được tạo,
 * mọi đường dẫn bên dưới trả 404 và web tự ẩn khung giả lập.
 */
@RestController
@RequestMapping("/demo/ghn-simulator")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.demo.ghn-simulator-enabled", havingValue = "true")
public class GhnSimulatorController {

    private final GhnSimulatorService ghnSimulatorService;

    /** Web gọi để biết có hiện khung giả lập không (tắt cờ → 404). */
    @GetMapping
    @PreAuthorize("hasRole('MODERATOR')")
    public ApiResponse<Map<String, Boolean>> status() {
        return ApiResponse.success(Map.of("enabled", true));
    }

    @PostMapping("/orders/{id}")
    @PreAuthorize("hasRole('MODERATOR')")
    public ApiResponse<SimulateGhnStatusResponse> simulate(
            Authentication authentication,
            @PathVariable UUID id,
            @RequestBody SimulateGhnStatusRequest request) {
        SimulateGhnStatusResponse result = ghnSimulatorService.simulate(
                authentication.getName(), id, request == null ? null : request.getStatus());
        return ApiResponse.success(result, "Đã giả lập GHN: " + result.getGhnStatusLabel());
    }

    /** Hàng trả người mua gửi về kho (mã thu hồi): picked | delivered. */
    @PostMapping("/returns/{id}/pickup")
    @PreAuthorize("hasRole('MODERATOR')")
    public ApiResponse<SimulateGhnStatusResponse> simulateReturnPickup(
            Authentication authentication,
            @PathVariable UUID id,
            @RequestBody SimulateGhnStatusRequest request) {
        SimulateGhnStatusResponse result = ghnSimulatorService.simulateReturnPickup(
                authentication.getName(), id, request == null ? null : request.getStatus());
        return ApiResponse.success(result, "Đã giả lập GHN: " + result.getGhnStatusLabel());
    }

    /** Kho gửi lại hàng trả không hợp lệ cho người mua: delivered | returned. */
    @PostMapping("/returns/{id}/ship-back")
    @PreAuthorize("hasRole('MODERATOR')")
    public ApiResponse<SimulateGhnStatusResponse> simulateReturnShipBack(
            Authentication authentication,
            @PathVariable UUID id,
            @RequestBody SimulateGhnStatusRequest request) {
        SimulateGhnStatusResponse result = ghnSimulatorService.simulateReturnShipBack(
                authentication.getName(), id, request == null ? null : request.getStatus());
        return ApiResponse.success(result, "Đã giả lập GHN: " + result.getGhnStatusLabel());
    }
}
