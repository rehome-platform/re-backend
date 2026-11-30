package com.rehome.rehome.controller;
import com.rehome.rehome.dto.response.ApiResponse;
import com.rehome.rehome.dto.response.BanSuggestionStateResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.service.AccountBanSuggestionService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/ban-suggestions") @RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR')")
public class BanSuggestionController {
    private final AccountBanSuggestionService service;
    @GetMapping("/{accountId}")
    public ApiResponse<BanSuggestionStateResponse> get(@AuthenticationPrincipal Account actor, @PathVariable UUID accountId) {
        return ApiResponse.success(service.get(actor, accountId));
    }
    @PostMapping("/{accountId}/dismiss")
    public ApiResponse<BanSuggestionStateResponse> dismiss(@AuthenticationPrincipal Account actor, @PathVariable UUID accountId) {
        return ApiResponse.success(service.dismiss(actor, accountId), "Đã bỏ qua đề xuất khóa tài khoản");
    }
}
