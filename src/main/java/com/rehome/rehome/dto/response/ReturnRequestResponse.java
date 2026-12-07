package com.rehome.rehome.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnRequestResponse {
    private String id;
    private String orderId;
    private String orderNo;
    private String status;
    private String reason;
    /** Ảnh người mua gửi khi tạo yêu cầu (ReturnPhotoSource.MEMBER). */
    private List<String> photoUrls;
    /** Ảnh bằng chứng kiểm hàng của Moderator (ReturnPhotoSource.MODERATOR). */
    private List<String> moderatorPhotoUrls;
    private List<String> packingPhotoUrls;

    /**
     * Id QueueItem loại RETURN đang mở cho yêu cầu này (dùng cho POST /queues/{queueItemId}/release);
     * null khi yêu cầu không còn trong hàng đợi.
     */
    private String queueItemId;

    private String ghnReturnTrackingCode;
    private boolean ghnFallbackUsed;
    private Instant handoverDeadline;

    private String invalidReturnChoice;
    private Instant pickupDeadline;

    private String resolutionNote;
    private Boolean matchesOriginal;
    private Boolean degraded;
    private Boolean counterfeitSuspected;
    private String conditionNote;
    private String itemAction;
    private BigDecimal refundAmount;

    private Instant createdAt;
    private Instant resolvedAt;
    private Instant pickedUpAt;
    private Instant sellerPickedUpAt;

    private String shipBackStatus;
    private BigDecimal shipBackFee;
    private Instant shipBackFeeDeadline;
    private Instant shipBackPaidAt;
    private String shipBackPaymentMethod;
    private Instant shipBackShipDeadline;
    private String shipBackTrackingCode;
    private Instant shipBackShippedAt;
    private Instant shipBackDeliveredAt;
    private Instant shipBackFailedAt;
    private String shipBackAddressId;
    private String shipBackRecipientName;
    private String shipBackPhone;
    private String shipBackAddressDetail;
    private String shipBackWardName;
    private String shipBackProvinceName;

    private String buyerName;
    private String buyerPhone;
    private String sellerName;

    private List<String> initialConsignmentPhotoUrls;

    private List<ReturnRequestHistoryItem> returnHistory;

    private BigDecimal compensationAmount;
    private BigDecimal halfCompensationAmount;

    private String sku;
    private String productName;
    private String brandName;
    private String size;

    private String sellerCode;

    private Short currentTerm;
    private Integer daysIntoTerm;
    private Integer termLengthDays;

    private BigDecimal commissionRate;
    private BigDecimal degradedCompensationRate;

    /** Món đã qua endOfTermDeadline: RELIST sẽ chuyển sang xử lý cuối kỳ thay vì lên sàn. */
    private boolean termExpired;

    /** Ca xuống cấp mở từ yêu cầu trả hàng này (apply-item-action DEGRADED), nếu có. */
    private String degradedCaseId;
    /** Nguồn của ca trên: luôn RETURN_SHIPPING với ca mở từ trả hàng. */
    private String degradedCaseSource;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ReturnRequestHistoryItem {
        private String id;
        private String status;
        private Boolean degraded;
        private Instant createdAt;
        private Instant resolvedAt;
    }
}
