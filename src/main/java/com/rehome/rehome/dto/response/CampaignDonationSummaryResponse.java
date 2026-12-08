package com.rehome.rehome.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * B58: tổng kết chiến dịch cho tổ chức sở hữu, đếm theo LƯỢT. Lượt ON_HOLD (tạm giữ, có thể bị chuyển
 * sang chiến dịch khác) không được tính ở đâu cả.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CampaignDonationSummaryResponse {

    /** Lượt quyên góp trực tiếp tại quầy (Donation source DIRECT). */
    private VerifiedCount direct;

    /** Lượt quyên góp món ký gửi (Donation source CONSIGNED_ITEM). */
    private VerifiedCount consigned;

    /** Ghi chép tổ chức tự nhận tại địa chỉ riêng (DonationNote). */
    private NoteCount ownAddress;

    /** direct.total + consigned.total. */
    private long verifiedCount;

    /** verifiedCount + ownAddress.total. */
    private long totalDonations;

    /** Tối đa 30 ảnh, mới nhất trước, không trùng. Không gồm ảnh bìa chiến dịch. */
    private List<Photo> photos;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class VerifiedCount {
        private long total;
        private long handedOver;
        private long pendingPickup;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class NoteCount {
        private long total;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Photo {
        private String url;

        /** CONSIGNED (ảnh đầu của món ký gửi) | DIRECT (ảnh lượt quầy) | NOTE (ảnh ghi chép). */
        private String kind;
    }
}
