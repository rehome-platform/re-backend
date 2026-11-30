package com.rehome.rehome.controller;

import com.rehome.rehome.dto.request.ProductLabelBatchRequest;
import com.rehome.rehome.dto.response.*;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.service.ProductLabelService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/products/sku-labels") @RequiredArgsConstructor
@PreAuthorize("hasRole('MODERATOR')")
public class ProductLabelController {
    private final ProductLabelService service;
    @GetMapping("/pending")
    public ApiResponse<PageResponse<ProductLabelItemResponse>> pending(@AuthenticationPrincipal Account moderator,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.pending(moderator, page, size));
    }
    @PostMapping
    public ResponseEntity<byte[]> download(@AuthenticationPrincipal Account moderator,
            @Valid @RequestBody ProductLabelBatchRequest request) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"sku-labels-A4.pdf\"")
                .body(service.download(moderator, request));
    }
    @PostMapping("/printed")
    public ApiResponse<List<ProductLabelItemResponse>> printed(@AuthenticationPrincipal Account moderator,
            @Valid @RequestBody ProductLabelBatchRequest request) {
        return ApiResponse.success(service.markPrinted(moderator, request), "Đã xác nhận in tem");
    }
}
