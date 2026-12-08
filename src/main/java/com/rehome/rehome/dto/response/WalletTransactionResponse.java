package com.rehome.rehome.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WalletTransactionResponse {
    private String id;
    private String transactionNo;
    private String type;
    private BigDecimal amount;
    private BigDecimal balanceAfter;
    private String relatedOrderId;
    private String relatedOrderNo;
    private String itemName;

    /** Mã món (SKU, vd HN-VL-000093): từ món trong đơn, hoặc món của ca hàng xuống cấp. */
    private String productId;

    /** Chỉ có với DEGRADED_COMPENSATION: id ca hàng xuống cấp. */
    private String degradedCaseId;

    private String payoutId;
    private String status;
    private String note;
    private Instant createdAt;
}
