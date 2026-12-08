package com.rehome.rehome.entity.marketplace;

import com.rehome.rehome.entity.auth.OrganizationProfile;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.*;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(name = "donation_notes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DonationNote {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private OrganizationProfile organization;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "campaign_id", nullable = true)
    private Campaign campaign;

    @Column(name = "donor_name", nullable = true, length = 255)
    private String donorName;

    @Column(name = "is_anonymous", nullable = false)
    @ColumnDefault("false")
    @Builder.Default
    private Boolean isAnonymous = false;

    @Column(name = "note", nullable = true, columnDefinition = "text")
    private String note;

    /**
     * Ảnh đồ tổ chức đã nhận (B55), tối đa 5, chỉ URL upload qua /uploads?folder=DONATION.
     * LAZY: map sang DTO phải List.copyOf trong transaction (open-in-view tắt, xem B54).
     * BatchSize: GET /campaigns/{id}/donation-notes nạp ảnh của cả trang bằng vài query thay vì 1 query/ghi chép.
     */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "donation_note_photos", joinColumns = @JoinColumn(name = "donation_note_id"))
    @OrderColumn(name = "display_order")
    @Column(name = "url", nullable = false, length = 2048)
    @BatchSize(size = 50)
    @Builder.Default
    private List<String> photoUrls = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Lần sửa gần nhất (B57); null nếu chưa sửa lần nào — app dựa vào đây để hiện "đã sửa". */
    @Column(name = "updated_at", nullable = true)
    private Instant updatedAt;

    @PrePersist
    private void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
    }
}
