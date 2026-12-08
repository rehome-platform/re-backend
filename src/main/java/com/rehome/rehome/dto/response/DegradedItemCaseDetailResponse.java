package com.rehome.rehome.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DegradedItemCaseDetailResponse {

    private String id;
    private String productId;
    private String productName;

    private List<String> photos;

    private String reason;

    private String moderatorNote;

    private BigDecimal compensationAmount;

    /**
     * Hai số đã dùng tính compensationAmount = basePrice − basePrice × commissionRate (B56).
     * STORAGE: giá bán + hoa hồng kỳ lúc mở ca; RETURN_SHIPPING: priceAtOrder + commissionRateApplied.
     * Null nếu ca mở trước B56 và không suy ra lại được đúng số tiền.
     */
    private BigDecimal basePrice;

    private BigDecimal commissionRate;

    private BigDecimal degradedCompensationRate;

    private BigDecimal paidAmount;

    private Instant receivedAt;

    private Instant decidedAt;

    private Instant decisionDeadline;

    private Instant pickupDeadline;

    private boolean autoDecided;

    private Instant pickedUpAt;

    private String status;

    private String decision;

    /** RETURN_SHIPPING (hỏng khi trả về) | STORAGE (hỏng khi bảo quản). */
    private String source;
}
