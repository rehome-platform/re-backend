package com.rehome.rehome.mapper;

import com.rehome.rehome.component.FeaturedListingManager;
import com.rehome.rehome.dto.response.MyProductResponse;
import com.rehome.rehome.entity.enums.DegradedItemCaseStatus;
import com.rehome.rehome.entity.enums.EndOfTermChoice;
import com.rehome.rehome.entity.marketplace.ConsignmentReceipt;
import com.rehome.rehome.entity.marketplace.DegradedItemCase;
import com.rehome.rehome.entity.marketplace.EndOfTermDecision;
import com.rehome.rehome.entity.marketplace.ItemWithdrawalRequest;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.util.ConsignmentCommission;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Component
public class ProductMapper {

    @org.springframework.beans.factory.annotation.Value("${app.end-of-term.take-back-pickup-deadline-days}")
    private long takeBackPickupDeadlineDays;


    public MyProductResponse toMyProduct(Product product, String photoUrl,
                                         EndOfTermDecision decision, OrderItem orderItem,
                                         ItemWithdrawalRequest withdrawal, DegradedItemCase degradedCase) {
        if (product == null) {
            return null;
        }
        return base(product, photoUrl, decision, orderItem, withdrawal, degradedCase).build();
    }

    public MyProductResponse toMyProductDetail(Product product, String photoUrl,
                                               EndOfTermDecision decision, OrderItem orderItem,
                                               ItemWithdrawalRequest withdrawal,
                                               DegradedItemCase degradedCase,
                                               List<MyProductResponse.PriceChange> priceChanges,
                                               List<MyProductResponse.TermInfo> termHistory) {
        if (product == null) {
            return null;
        }
        return base(product, photoUrl, decision, orderItem, withdrawal, degradedCase)
                .priceChanges(priceChanges)
                .termHistory(termHistory)
                .build();
    }

    /** Nguồn vô thừa nhận chỉ có nghĩa khi món đang UNCLAIMED, hoặc đã trao đi từ trạng thái đó (DONATED). */
    public static com.rehome.rehome.entity.enums.UnclaimedReason unclaimedReason(Product product) {
        return product.getStatus() == com.rehome.rehome.entity.enums.ProductStatus.UNCLAIMED
                || product.getStatus() == com.rehome.rehome.entity.enums.ProductStatus.DONATED
                ? product.getUnclaimedReason() : null;
    }

    private MyProductResponse.MyProductResponseBuilder base(Product p, String photoUrl,
                                                            EndOfTermDecision d, OrderItem oi,
                                                            ItemWithdrawalRequest w,
                                                            DegradedItemCase dc) {
        ConsignmentReceipt r = p.getConsignmentReceipt();
        Order o = oi == null ? null : oi.getOrder();
        return MyProductResponse.builder()
                .id(p.getId())
                .productName(p.getName())
                .status(p.getStatus())
                .unclaimedReason(unclaimedReason(p))
                .photoUrl(photoUrl)
                .brandName(p.getBrand().getName())
                .size(p.getSize())
                .agreedPrice(r.getAgreedPrice())
                .floorPrice(r.getFloorPrice())
                .currentPrice(p.getCurrentPrice())
                .warehouseId(p.getWarehouse().getId())
                .warehouseName(p.getWarehouse().getName())
                .currentTerm(p.getCurrentTerm())
                .termStartedAt(p.getTermStartedAt())
                .currentTermEndsAt(p.getTermStartedAt().plus(Duration.ofDays(r.getTermLengthDays())))
                .endOfTermDeadline(p.getEndOfTermDeadline())
                .lastPriceChangedAt(p.getLastPriceChangedAt())
                .endOfTermDecision(d == null ? null
                        : new MyProductResponse.EndOfTermDecisionInfo(
                        d.getId(), d.getDeadline(), d.getDecision(),
                        d.getNewReceipt() == null ? null : d.getNewReceipt().getId(),
                        d.getDecidedAt(), d.getTakenBackAt(),
                        d.getDecision() == com.rehome.rehome.entity.enums.EndOfTermChoice.TAKE_BACK
                                && d.getDecidedAt() != null
                                ? d.getDecidedAt().plus(Duration.ofDays(takeBackPickupDeadlineDays)) : null))
                .order(o == null ? null
                        : new MyProductResponse.OrderRef(
                        o.getId(), o.getOrderNo(), o.getStatus(),
                        oi.getCommissionRateApplied(), oi.getTermApplied(), o.getCreatedAt(),
                        o.getAutoCompleteDeadline(), o.getPayoutAt()))
                .expectedPayout(ConsignmentCommission.payout(
                        p.getCurrentPrice(),
                        ConsignmentCommission.rateForTerm(r, p.getCurrentTerm())))
                .termLengthDays(r.getTermLengthDays())
                .maxRenewals(r.getMaxRenewals())
                .commissionRateTerm1(r.getCommissionRateTerm1())
                .commissionRateTerm2(r.getCommissionRateTerm2())
                .commissionRateTerm3(r.getCommissionRateTerm3())
                .withdrawalRequest(w == null ? null
                        : new MyProductResponse.WithdrawalRef(
                        w.getId(), w.getStatus().name(), w.getPickupDeadline()))
                .degradedCase(dc == null ? null
                        : new MyProductResponse.DegradedCaseRef(
                        dc.getId(), (dc.getChoice() == null ? DegradedItemCaseStatus.PENDING_DECISION
                                : DegradedItemCaseStatus.DECIDED).name(), dc.getDecisionDeadline(),
                        dc.getChoice() == null ? null : dc.getChoice().name(), dc.getPickedUpAt(),
                        dc.getPaidAmount(), dc.getDecidedAt(), dc.resolvedSource().name(),
                        dc.getPickupDeadline()))
                .receiptId(currentReceiptId(r, d))
                .freeWithdrawalWindowDays(r.getFreeWithdrawalWindowDays())
                .withdrawalFee(r.getWithdrawalFee())
                .featured(FeaturedListingManager.isFeatured(p))
                .featuredUntil(p.getFeaturedUntil());
    }

    private static UUID currentReceiptId(ConsignmentReceipt original, EndOfTermDecision d) {
        if (d != null && d.getDecision() == EndOfTermChoice.RE_CONSIGN) {
            ConsignmentReceipt reConsigned = d.getNewReceipt();
            if (reConsigned != null && reConsigned.getConfirmedAt() != null) {
                return reConsigned.getId();
            }
        }
        return original.getId();
    }
}