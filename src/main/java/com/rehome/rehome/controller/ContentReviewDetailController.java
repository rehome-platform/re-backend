package com.rehome.rehome.controller;

import com.rehome.rehome.dto.response.ApiResponse;
import com.rehome.rehome.service.ContentReviewDetailService;
import com.rehome.rehome.service.ContentReviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/content-reviews")
@PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR')")
@RequiredArgsConstructor
public class ContentReviewDetailController {
    private final ContentReviewDetailService details;

    @GetMapping("/{kind}/{id}")
    public ApiResponse<ContentReviewDetailService.Detail> detail(
            @PathVariable ContentReviewService.Kind kind, @PathVariable UUID id) {
        return ApiResponse.success(details.detail(kind, id), "OK");
    }
}
