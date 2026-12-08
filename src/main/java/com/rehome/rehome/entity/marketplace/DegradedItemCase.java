package com.rehome.rehome.entity.marketplace;

import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.DegradedItemCaseSource;
import com.rehome.rehome.entity.enums.DegradedItemChoice;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "degraded_item_cases")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DegradedItemCase {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "return_request_id", nullable = true)
    private ReturnRequest returnRequest;

    @Enumerated(EnumType.STRING)
    @Column(name = "choice", nullable = true)
    private DegradedItemChoice choice;

    @Column(name = "compensation_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal compensationAmount;

    @Column(name = "paid_amount", nullable = true, precision = 19, scale = 2)
    private BigDecimal paidAmount;

    /**
     * Snapshot lúc mở ca của 2 số đã dùng để tính compensationAmount (B56): STORAGE = currentPrice và
     * hoa hồng kỳ hiện tại; RETURN_SHIPPING = priceAtOrder và commissionRateApplied. Giữ lại để app hiện
     * đúng phép tính kể cả khi giá món / kỳ ký gửi đổi sau đó. Null với ca mở trước B56.
     */
    @Column(name = "base_price", nullable = true, precision = 19, scale = 2)
    private BigDecimal basePrice;

    @Column(name = "commission_rate", nullable = true, precision = 10, scale = 6)
    private BigDecimal commissionRate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "moderator_id", nullable = false)
    private Account moderator;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "decided_at", nullable = true)
    private Instant decidedAt;

    @Column(name = "notes", nullable = true, columnDefinition = "text")
    private String notes;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "degraded_item_case_photos", joinColumns = @JoinColumn(name = "degraded_item_case_id"))
    @Column(name = "image_url", nullable = false, length = 2048)
    @OrderColumn(name = "position")
    @Builder.Default
    private List<String> photos = new ArrayList<>();

    @Column(name = "picked_up_at", nullable = true)
    private Instant pickedUpAt;

    @Column(name = "decision_deadline", nullable = true)
    private Instant decisionDeadline;

    /**
     * RETURN_SHIPPING (hỏng khi trả về) | STORAGE (hỏng khi bảo quản). Nullable chỉ vì các ca cũ
     * trước B49; đọc qua {@link #resolvedSource()}.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = true, length = 32)
    private DegradedItemCaseSource source;

    /** PARTIAL_WITH_ITEM_BACK: hạn đến quầy lấy món = decidedAt + counter_pickup_days. */
    @Column(name = "pickup_deadline", nullable = true)
    private Instant pickupDeadline;

    @Column(name = "pickup_reminder_sent_at", nullable = true)
    private Instant pickupReminderSentAt;

    /** Job đánh dấu quá hạn lấy món (món chuyển UNCLAIMED / DEGRADED_NOT_PICKED_UP). */
    @Column(name = "pickup_expired_at", nullable = true)
    private Instant pickupExpiredAt;

    @Column(name = "last_reminder_sent_at", nullable = true)
    private Instant lastReminderSentAt;

    @Column(nullable = false)
    @org.hibernate.annotations.ColumnDefault("false")
    private boolean itemDonated;

    /** Nguồn của ca; ca cũ chưa ghi source thì suy ra từ việc có gắn yêu cầu trả hàng hay không. */
    public DegradedItemCaseSource resolvedSource() {
        if (source != null) return source;
        return returnRequest != null ? DegradedItemCaseSource.RETURN_SHIPPING : DegradedItemCaseSource.STORAGE;
    }

    @PrePersist
    private void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
    }
    @Version
    @Column(nullable = false)
    @org.hibernate.annotations.ColumnDefault("0")
    private long version;
}
