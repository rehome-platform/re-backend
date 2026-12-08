package com.rehome.rehome.dto.request;

import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateCampaignDonationNoteRequest {
    private String donorName;
    private Boolean isAnonymous;

    @Size(max = 500, message = "note tối đa 500 ký tự.")
    private String note;

    /** Không bắt buộc. Chỉ nhận URL đã upload qua /uploads?folder=DONATION (service kiểm tra). */
    @Size(max = 5, message = "Tối đa 5 ảnh.")
    private List<String> photoUrls;

    public CreateCampaignDonationNoteRequest(String donorName, Boolean isAnonymous, String note) {
        this(donorName, isAnonymous, note, null);
    }
}
