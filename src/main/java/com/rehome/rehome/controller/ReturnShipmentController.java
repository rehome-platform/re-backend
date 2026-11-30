package com.rehome.rehome.controller;

import com.rehome.rehome.dto.response.ApiResponse;
import com.rehome.rehome.dto.response.ShipmentLabelResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.service.ReturnShipmentService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/return-requests") @RequiredArgsConstructor
@PreAuthorize("hasRole('MODERATOR')")
public class ReturnShipmentController {
    private final ReturnShipmentService service;
    @GetMapping("/{id}/shipment-label")
    public ApiResponse<ShipmentLabelResponse> returnLabel(@AuthenticationPrincipal Account moderator,
            @PathVariable UUID id, @RequestParam(defaultValue = "A5") String size) {
        return ApiResponse.success(service.label(moderator, id, false, size));
    }
    @PostMapping("/{id}/reshipment")
    public ApiResponse<ShipmentLabelResponse> createReshipment(@AuthenticationPrincipal Account moderator, @PathVariable UUID id) {
        return ApiResponse.success(service.createReshipment(moderator, id), "Đã tạo vận đơn gửi lại");
    }
    @GetMapping({"/{id}/reshipment-label", "/{id}/ship-back/label"})
    public ApiResponse<ShipmentLabelResponse> reshipmentLabel(@AuthenticationPrincipal Account moderator,
            @PathVariable UUID id, @RequestParam(defaultValue = "A5") String size) {
        return ApiResponse.success(service.label(moderator, id, true, size));
    }
}
