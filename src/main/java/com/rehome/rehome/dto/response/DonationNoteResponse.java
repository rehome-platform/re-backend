package com.rehome.rehome.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DonationNoteResponse {
    private String id;
    private String campaignId;
    private String donorName;

    @JsonProperty("isAnonymous")
    private boolean isAnonymous;

    private String note;

    /** Rỗng (không null) khi ghi chép không có ảnh. */
    private List<String> photoUrls;

    private Instant createdAt;

    /** Null nếu ghi chép chưa được sửa lần nào. */
    private Instant updatedAt;
}
