package com.rehome.rehome.entity.marketplace;

import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.util.VietnameseText;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import lombok.*;
import org.hibernate.annotations.ColumnDefault;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "products")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Product implements Persistable<String> {
    // Mã SKU Moderator gán lúc nhập kho, ví dụ Q7-AK-000845
    @Id
    @Column(name = "id", nullable = false, length = 255)
    private String id;

    // Biên nhận sinh ra sản phẩm này, quan hệ 1-1
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "consignment_receipt_id", nullable = false, unique = true)
    private ConsignmentReceipt consignmentReceipt;

    // Người ký gửi, cũng là người nhận tiền khi bán được
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Account member;

    // Kho đang giữ hàng
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false)
    private Warehouse warehouse;

    // Danh mục, cũng quyết định slot thử đồ Áo hay Quần
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    // Thương hiệu
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "brand_id", nullable = false)
    private Brand brand;

    // Tên sản phẩm hiển thị trên sàn
    @Column(name = "name", nullable = false, length = 255)
    private String name;

    // Bản không dấu + viết thường của name, chỉ để GET /products tìm được khi gõ không dấu.
    // Luôn được dẫn xuất lại từ name trong @PrePersist/@PreUpdate nên không set tay ở service.
    @Column(name = "name_normalized", nullable = true, length = 255)
    private String nameNormalized;

    // Kích cỡ, ví dụ M
    @Column(name = "size", nullable = true, length = 255)
    private String size;

    @Column(name = "color", length = 100)
    private String color;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "label_printed_at")
    private Instant labelPrintedAt;

    @Column(name = "label_printed_by")
    private java.util.UUID labelPrintedBy;

    @Column(name = "donated_to_organization_id")
    private java.util.UUID donatedToOrganizationId;

    // Tình trạng theo kết quả kiểm định của Moderator
    @Column(name = "condition_note", nullable = false, columnDefinition = "text")
    private String conditionNote;

    // Giá đang bán; Member hạ được nhưng không dưới giá sàn
    @Column(name = "current_price", nullable = false, precision = 19, scale = 2)
    private BigDecimal currentPrice;

    // ON_SALE / RESERVED / SOLD / WITHDRAWN / UNCLAIMED / DONATED / DESTROYED / RETURNED
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @ColumnDefault("'ON_SALE'")
    @Builder.Default
    private ProductStatus status = ProductStatus.ON_SALE;

    // Kỳ ký gửi đang chạy: 1, 2 hay 3 — quyết định tỷ lệ hoa hồng
    @Column(name = "current_term", nullable = false)
    @ColumnDefault("1")
    @Builder.Default
    private Short currentTerm = (short) 1;

    // Ngày bắt đầu kỳ hiện tại, mốc tính cửa sổ rút miễn phí 7 ngày
    @Column(name = "term_started_at", nullable = false)
    private Instant termStartedAt;

    @Column(name = "last_price_reduced_on", nullable = true)
    private LocalDate lastPriceReducedOn;

    // Ngày hết kỳ cuối (ngày 90), lúc này gỡ khỏi sàn
    @Column(name = "end_of_term_deadline", nullable = true)
    private Instant endOfTermDeadline;

    // Hạn 30 ngày Member chọn cách xử lý cuối kỳ; quá hạn thành UNCLAIMED
    @Column(name = "unclaimed_decision_deadline", nullable = true)
    private Instant unclaimedDecisionDeadline;

    // Ưu tiên hiển thị trên sàn + nhãn "Nổi bật" (quyền lợi gói VIP). "Đang nổi bật" =
    // featured_until IS NOT NULL AND featured_until > now(), nên không cần job dọn - chỉ so sánh
    // lúc query. Hệ thống tự set/clear ở 4 thời điểm (xem FeaturedListingManager), Member không
    // có endpoint nào để bật/tắt.
    //
    // Vì sao là một cột tính sẵn thay vì join sang member_subscriptions lúc query?
    // GET /products là màn nóng nhất, dùng Specification + sort; join cho MỌI dòng sẽ đắt.
    @Column(name = "featured_until", nullable = true)
    private Instant featuredUntil;

    @Column(name = "featured_rank")
    private Integer featuredRank;

    // Thời điểm nhập kho
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    // Thời điểm cập nhật gần nhất
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "last_price_changed_at", nullable = true)
    private Instant lastPriceChangedAt;

    @PrePersist
    private void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        nameNormalized = VietnameseText.normalize(name);
    }

    @PreUpdate
    private void onUpdate() {
        updatedAt = Instant.now();
        nameNormalized = VietnameseText.normalize(name);
    }

    @Transient
    @Builder.Default
    private boolean isNew = true;

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNew = false;
    }
    @Version
    @Column(nullable = false)
    @org.hibernate.annotations.ColumnDefault("0")
    private long version;
}
