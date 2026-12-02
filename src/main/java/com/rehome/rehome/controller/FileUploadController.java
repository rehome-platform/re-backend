package com.rehome.rehome.controller;

import com.rehome.rehome.dto.response.ApiResponse;
import com.rehome.rehome.dto.response.UploadedFileResponse;
import com.rehome.rehome.entity.enums.UploadFolder;
import com.rehome.rehome.service.FileUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/uploads")
@RequiredArgsConstructor
public class FileUploadController {

    private final FileUploadService fileUploadService;

    /** Legacy upload: validates file type/size/content, but does not classify clothing. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    @io.swagger.v3.oas.annotations.Operation(summary = "Upload file without product clothing validation")
    public ResponseEntity<ApiResponse<UploadedFileResponse>> uploadLegacy(
            @RequestPart("file") MultipartFile file,
            @RequestParam("folder") UploadFolder folder) {
        UploadedFileResponse uploaded = fileUploadService.uploadWithoutProductImageValidation(file, folder);
        return ResponseEntity.ok(ApiResponse.success(uploaded, "Đã tải file lên"));
    }

    /** Product upload: always stores under PRODUCTS and requires a clothing verdict. */
    @PostMapping(value = "/products", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    @io.swagger.v3.oas.annotations.Operation(summary = "Upload product photo after clothing classification")
    public ResponseEntity<ApiResponse<UploadedFileResponse>> uploadProductImage(
            @RequestPart("file") MultipartFile file) {
        UploadedFileResponse uploaded = fileUploadService.upload(file, UploadFolder.PRODUCTS);
        return ResponseEntity.ok(ApiResponse.success(uploaded, "Đã tải ảnh sản phẩm lên"));
    }
}
