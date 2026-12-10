package com.rehome.rehome.dto.response;

import com.rehome.rehome.entity.enums.ConsignmentFormStatus;
import com.rehome.rehome.entity.enums.ItemWithdrawalStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MemberTasksResponse {
    private boolean identityConfirmed;
    private Instant identityConfirmedAt;
    private Instant identityExpiresAt;
    private UUID identityConfirmedBy;
    private List<PendingFormItem> pendingForms;
    private List<PendingWithdrawalItem> pendingWithdrawals;
    private List<PendingEndOfTermItem> pendingEndOfTerm;
    private List<PendingDegradedItemItem> pendingDegradedItems;
    private List<PendingInvalidReturnItem> pendingInvalidReturns;
    private List<PendingReturnToSellerItem> pendingReturnToSeller;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PendingReturnToSellerItem {
        private UUID id;
        private String orderNo;
        private String productId;
        private String productName;
        private Instant resolvedAt;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PendingFormItem {
        private UUID id;
        private String productName;
        private BigDecimal desiredPrice;
        private ConsignmentFormStatus status;
        private Instant createdAt;
        private UUID receiptId;
        private Instant confirmedAt;
        private com.rehome.rehome.entity.enums.ModeratorResumeStep resumeStep;
        private String productSku;
        private com.rehome.rehome.entity.enums.ProductStatus productStatus;
        private UUID activeWithdrawalId;
        private ItemWithdrawalStatus activeWithdrawalStatus;
        private String displayStatus;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PendingWithdrawalItem {
        private UUID id;
        private String productId;
        private String productName;
        private BigDecimal feeCharged;
        /** true khi không có phí hoặc Member đã trả phí — cùng điều kiện mở khóa bàn giao ở quầy. */
        private Boolean feePaid;
        private Instant feePaidAt;
        private Instant pickupDeadline;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PendingEndOfTermItem {
        private UUID id;
        private String productId;
        private String productName;
        private Instant deadline;
        private Instant pickupDeadline;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PendingDegradedItemItem {
        private UUID id;
        private String productId;
        private String productName;
        private BigDecimal paidAmount;
        private Instant decidedAt;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PendingInvalidReturnItem {
        private UUID id;
        private String productId;
        private String productName;
        private Instant pickupDeadline;
        private Instant createdAt;
    }
}
