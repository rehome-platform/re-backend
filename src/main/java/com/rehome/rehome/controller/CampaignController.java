package com.rehome.rehome.controller;

import com.rehome.rehome.dto.request.CreateCampaignDonationNoteRequest;
import com.rehome.rehome.dto.request.CreateCampaignRequest;
import com.rehome.rehome.dto.response.ApiResponse;
import com.rehome.rehome.dto.response.CampaignPublicResponse;
import com.rehome.rehome.dto.response.CampaignDonationSummaryResponse;
import com.rehome.rehome.dto.response.CampaignStatusResponse;
import com.rehome.rehome.dto.response.DonationNoteResponse;
import com.rehome.rehome.dto.response.PageResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.service.CampaignService;
import com.rehome.rehome.service.DonationService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/campaigns")
@RequiredArgsConstructor
public class CampaignController {

    private final CampaignService campaignService;
    private final DonationService donationService;

    @GetMapping
    @Operation(summary = "Danh sách chiến dịch công khai xuyên tổ chức, mặc định chỉ chiến dịch đang mở")
    public ResponseEntity<ApiResponse<PageResponse<CampaignPublicResponse>>> listPublicCampaigns(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                campaignService.listPublicCampaigns(search, status, warehouseId, page, size)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Xem chi tiết công khai 1 chiến dịch (F-083), kèm donationNoteCount nếu là tổ chức sở hữu")
    public ResponseEntity<ApiResponse<CampaignPublicResponse>> getPublicDetail(
            @PathVariable UUID id,
            @AuthenticationPrincipal Account account) {
        CampaignPublicResponse result = campaignService.getPublicDetail(
                id, account != null ? account.getId() : null);
        return ResponseEntity.ok(ApiResponse.success(result));
    }

    @PostMapping
    @PreAuthorize("hasRole('ORGANIZATION')")
    @Operation(summary = "Tổ chức tạo chiến dịch mới, chặn nếu đã đạt hạn mức đang chạy (F-098/F-099)")
    public ResponseEntity<ApiResponse<CampaignStatusResponse>> createCampaign(
            @RequestBody CreateCampaignRequest request,
            @AuthenticationPrincipal Account account) {
        CampaignStatusResponse result = campaignService.createCampaign(account.getId(), request);
        return ResponseEntity.status(201)
                .body(ApiResponse.success(result, 201, "Đã tạo chiến dịch"));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ORGANIZATION')")
    @Operation(summary = "Sửa chiến dịch, chỉ khi đang mở (F-100)")
    public ResponseEntity<ApiResponse<CampaignPublicResponse>> updateCampaign(
            @PathVariable UUID id,
            @RequestBody CreateCampaignRequest request,
            @AuthenticationPrincipal Account account) {
        CampaignPublicResponse result = campaignService.updateCampaign(account.getId(), id, request);
        return ResponseEntity.ok(ApiResponse.success(result, "Đã cập nhật chiến dịch"));
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasRole('ORGANIZATION')")
    @Operation(summary = "Tổ chức đóng chiến dịch trước hạn (F-101)")
    public ResponseEntity<ApiResponse<CampaignStatusResponse>> closeCampaign(
            @PathVariable UUID id,
            @AuthenticationPrincipal Account account) {
        CampaignStatusResponse result = campaignService.closeCampaign(account.getId(), id);
        return ResponseEntity.ok(ApiResponse.success(result, "Đã đóng chiến dịch"));
    }

    @PostMapping("/{id}/donation-notes")
    @PreAuthorize("hasRole('ORGANIZATION')")
    @Operation(summary = "Tổ chức ghi note quyên góp tại địa chỉ riêng, gắn với chiến dịch (OC-08)")
    public ResponseEntity<ApiResponse<DonationNoteResponse>> createDonationNote(
            @PathVariable UUID id,
            @Valid @RequestBody CreateCampaignDonationNoteRequest request,
            @AuthenticationPrincipal Account account) {
        DonationNoteResponse result = donationService.createCampaignDonationNote(account.getId(), id, request);
        return ResponseEntity.status(201)
                .body(ApiResponse.success(result, 201, "Đã ghi nhận note quyên góp"));
    }

    @GetMapping("/{id}/donation-notes")
    @PreAuthorize("hasRole('ORGANIZATION')")
    @Operation(summary = "Tổ chức xem các note quyên góp của chính chiến dịch mình, mới nhất trước (OC-08)")
    public ResponseEntity<ApiResponse<PageResponse<DonationNoteResponse>>> listCampaignDonationNotes(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Account account) {
        PageResponse<DonationNoteResponse> result =
                donationService.listCampaignDonationNotes(account.getId(), id, page, size);
        return ResponseEntity.ok(ApiResponse.success(result));
    }

    @PutMapping("/{id}/donation-notes/{noteId}")
    @PreAuthorize("hasRole('ORGANIZATION')")
    @Operation(summary = "Tổ chức sửa note quyên góp của chiến dịch đang mở; photoUrls là danh sách ảnh cuối cùng (B57)")
    public ResponseEntity<ApiResponse<DonationNoteResponse>> updateDonationNote(
            @PathVariable UUID id,
            @PathVariable UUID noteId,
            @Valid @RequestBody CreateCampaignDonationNoteRequest request,
            @AuthenticationPrincipal Account account) {
        DonationNoteResponse result = donationService.updateCampaignDonationNote(account.getId(), id, noteId, request);
        return ResponseEntity.ok(ApiResponse.success(result, "Đã cập nhật note quyên góp"));
    }

    @DeleteMapping("/{id}/donation-notes/{noteId}")
    @PreAuthorize("hasRole('ORGANIZATION')")
    @Operation(summary = "Tổ chức xoá note quyên góp của chiến dịch đang mở (B57)")
    public ResponseEntity<ApiResponse<Void>> deleteDonationNote(
            @PathVariable UUID id,
            @PathVariable UUID noteId,
            @AuthenticationPrincipal Account account) {
        donationService.deleteCampaignDonationNote(account.getId(), id, noteId);
        return ResponseEntity.ok(ApiResponse.success(null, "Đã xoá note quyên góp"));
    }

    @GetMapping("/{id}/summary")
    @PreAuthorize("hasRole('ORGANIZATION')")
    @Operation(summary = "Tổng kết chiến dịch theo lượt + ảnh cho bài tổng kết, chỉ tổ chức sở hữu (B58)")
    public ResponseEntity<ApiResponse<CampaignDonationSummaryResponse>> getCampaignSummary(
            @PathVariable UUID id,
            @AuthenticationPrincipal Account account) {
        return ResponseEntity.ok(ApiResponse.success(donationService.getCampaignSummary(account.getId(), id)));
    }
    @org.springframework.web.bind.annotation.PatchMapping("/{id}/unhide")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<ApiResponse<CampaignStatusResponse>> unhideCampaign(
            @AuthenticationPrincipal Account moderator, @PathVariable UUID id,
            @Valid @RequestBody CampaignUnhideRequest request) {
        return ResponseEntity.ok(ApiResponse.success(campaignService.unhideCampaign(moderator, id, request.reason())));
    }

    public record CampaignUnhideRequest(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 1000) String reason) {
    }
}
