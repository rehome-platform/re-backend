package com.rehome.rehome.dto.request;

import java.util.List;

/**
 * @param action            RELIST | DEGRADED
 * @param evidenceImageUrls DEGRADED: 2–5 ảnh bằng chứng hàng hỏng khi trả về
 * @param conditionNote     DEGRADED: nhận xét tình trạng hàng (bắt buộc)
 */
public record ApplyReturnItemActionRequest(
        @jakarta.validation.constraints.NotBlank String action,
        List<String> evidenceImageUrls,
        String conditionNote) {

    public ApplyReturnItemActionRequest(String action) {
        this(action, null, null);
    }
}
