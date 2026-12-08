package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.util.NotificationFormatting;

import com.rehome.rehome.entity.enums.NotificationType;
import com.rehome.rehome.entity.enums.ReturnPhotoSource;
import com.rehome.rehome.entity.enums.NotificationTargetType;

import com.rehome.rehome.component.AuditLogger;
import com.rehome.rehome.entity.enums.WarehouseAuditGroup;
import com.rehome.rehome.constant.SystemConfigKeys;
import com.rehome.rehome.dto.request.DecideDegradedItemCaseRequest;
import com.rehome.rehome.dto.request.OpenDegradedItemCaseRequest;
import com.rehome.rehome.dto.response.DegradedItemCaseDetailResponse;
import com.rehome.rehome.dto.response.DegradedItemCaseResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.component.DegradedCompensationCalculator;
import com.rehome.rehome.entity.enums.DegradedItemCaseSource;
import com.rehome.rehome.entity.enums.DegradedItemCaseStatus;
import com.rehome.rehome.entity.enums.DegradedItemChoice;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.marketplace.DegradedItemCase;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.ReturnRequest;
import com.rehome.rehome.entity.marketplace.ReturnRequestPhoto;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.BadRequestException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.repository.DegradedItemCaseRepository;
import com.rehome.rehome.repository.OrderItemRepository;
import com.rehome.rehome.repository.ProductRepository;
import com.rehome.rehome.repository.ReturnRequestPhotoRepository;
import com.rehome.rehome.service.DegradedCompensationService;
import com.rehome.rehome.service.DegradedItemCaseService;
import com.rehome.rehome.service.SystemConfigReader;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DegradedItemCaseServiceImpl implements DegradedItemCaseService {
    private final com.rehome.rehome.component.BusinessNotifications businessNotifications;

    private final AuditLogger auditLogger;

    private final DegradedItemCaseRepository degradedItemCaseRepository;
    private final ProductRepository productRepository;
    private final DegradedCompensationService degradedCompensationService;
    private final ReturnRequestPhotoRepository returnRequestPhotoRepository;
    private final OrderItemRepository orderItemRepository;
    private final SystemConfigReader systemConfigReader;

    /**
     * Mở ca STORAGE: món hỏng khi đang bảo quản. Chỉ nhận món ON_SALE; hàng trả về báo hỏng
     * qua POST /return-requests/{id}/item-action (action = DEGRADED), không qua đây.
     */
    @Override
    @Transactional
    public DegradedItemCaseDetailResponse open(Account moderator, OpenDegradedItemCaseRequest request) {
        if (request == null || !StringUtils.hasText(request.getProductId())) {
            throw new BadRequestException("productId là bắt buộc.");
        }
        if (moderator.getWarehouse() == null) {
            throw new AppException(ErrorCode.MODERATOR_NO_WAREHOUSE);
        }
        validateEvidence(request.getPhotos(), request.getNotes());

        Product product = productRepository.findByIdForUpdate(request.getProductId())
                .orElseThrow(() -> new AppException(ErrorCode.PRODUCT_NOT_FOUND));

        if (!product.getWarehouse().getId().equals(moderator.getWarehouse().getId())) {
            throw new AppException(ErrorCode.PRODUCT_NOT_IN_YOUR_WAREHOUSE);
        }
        requireNoOpenCase(product);
        if (product.getStatus() != ProductStatus.ON_SALE) {
            throw new AppException(ErrorCode.DEGRADED_ITEM_CASE_PRODUCT_NOT_ON_SALE);
        }

        DegradedItemCase degradedCase = createCase(moderator, product, DegradedItemCaseSource.STORAGE,
                null, null, request.getPhotos(), request.getNotes());
        return toDetailResponse(degradedCase);
    }

    @Override
    @Transactional
    public DegradedItemCase openForReturn(Account moderator, ReturnRequest returnRequest, OrderItem orderItem,
                                          List<String> photos, String notes) {
        validateEvidence(photos, notes);
        Product product = productRepository.findByIdForUpdate(orderItem.getProduct().getId())
                .orElseThrow(() -> new AppException(ErrorCode.PRODUCT_NOT_FOUND));
        requireNoOpenCase(product);
        return createCase(moderator, product, DegradedItemCaseSource.RETURN_SHIPPING,
                returnRequest, orderItem, photos, notes);
    }

    /** Mọi đường mở ca: 2–5 ảnh + nhận xét bắt buộc. */
    private static void validateEvidence(List<String> photos, String notes) {
        long validPhotos = photos == null ? 0 : photos.stream().filter(StringUtils::hasText).count();
        if (photos == null || validPhotos != photos.size() || validPhotos < 2 || validPhotos > 5) {
            throw new AppException(ErrorCode.DEGRADED_ITEM_CASE_PHOTOS_INVALID);
        }
        if (!StringUtils.hasText(notes)) {
            throw new AppException(ErrorCode.DEGRADED_ITEM_CASE_NOTES_REQUIRED);
        }
    }

    private void requireNoOpenCase(Product product) {
        if (degradedItemCaseRepository.existsOpenByProductId(product.getId())) {
            throw new AppException(ErrorCode.DEGRADED_ITEM_CASE_ALREADY_OPEN);
        }
    }

    private DegradedItemCase createCase(Account moderator, Product product, DegradedItemCaseSource source,
                                        ReturnRequest returnRequest, OrderItem orderItem,
                                        List<String> photos, String notes) {
        DegradedCompensationCalculator.Breakdown breakdown =
                DegradedCompensationCalculator.breakdown(source, product, orderItem);
        DegradedItemCase degradedCase = DegradedItemCase.builder()
                .product(product)
                .moderator(moderator)
                .source(source)
                .returnRequest(returnRequest)
                .compensationAmount(breakdown.amount())
                .basePrice(breakdown.basePrice())
                .commissionRate(breakdown.commissionRate())
                .notes(notes.trim())
                .photos(new java.util.ArrayList<>(photos))
                .decisionDeadline(Instant.now().plus(Duration.ofDays(decisionDeadlineDays())))
                .build();
        degradedItemCaseRepository.save(degradedCase);

        product.setStatus(ProductStatus.WAREHOUSE);
        productRepository.save(product);

        businessNotifications.send(product.getMember(), NotificationType.DEGRADED_ITEM,
                "Cần chọn phương án cho món xuống cấp",
                "Món " + product.getName() + ": vui lòng chọn phương án trước hạn "
                        + NotificationFormatting.deadline(degradedCase.getDecisionDeadline()) + ".",
                NotificationTargetType.DEGRADED_ITEM_CASE, degradedCase.getId());

        auditLogger.logWarehouseOp(moderator, product.getWarehouse(), WarehouseAuditGroup.INVENTORY,
                "OPEN_DEGRADED_CASE", "DEGRADED_ITEM_CASE", degradedCase.getId().toString(), source.name(),
                product.getId());
        return degradedCase;
    }

    private int decisionDeadlineDays() {
        return systemConfigReader.getInt(
                SystemConfigKeys.DEGRADED_ITEM_DECISION_DAYS,
                SystemConfigKeys.DEFAULT_DEGRADED_ITEM_DECISION_DAYS);
    }

    private int counterPickupDays() {
        int configured = systemConfigReader.getInt(
                SystemConfigKeys.COUNTER_PICKUP_DAYS, SystemConfigKeys.DEFAULT_COUNTER_PICKUP_DAYS);
        return configured > 0 ? configured : SystemConfigKeys.DEFAULT_COUNTER_PICKUP_DAYS;
    }

    @Override
    @Transactional
    public DegradedItemCaseResponse decide(Account account, UUID id, DecideDegradedItemCaseRequest request) {

        if (request == null || !StringUtils.hasText(request.getChoice())) {
            throw new BadRequestException("choice là bắt buộc.");
        }

        DegradedItemChoice choice = parseChoice(request.getChoice());

        DegradedItemCase degradedCase = degradedItemCaseRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new AppException(ErrorCode.DEGRADED_ITEM_CASE_NOT_FOUND));

        if (!degradedCase.getProduct().getMember().getId().equals(account.getId())) {
            throw new AppException(ErrorCode.DEGRADED_ITEM_CASE_FORBIDDEN);
        }

        if (degradedCase.getChoice() == DegradedItemChoice.UNCLAIMED) {
            throw new AppException(ErrorCode.DECISION_EXPIRED);
        }
        if (degradedCase.getChoice() != null) {
            throw new AppException(ErrorCode.DEGRADED_ITEM_CASE_ALREADY_DECIDED);
        }
        if (degradedCase.getDecisionDeadline() != null && Instant.now().isAfter(degradedCase.getDecisionDeadline())) {
            throw new AppException(ErrorCode.DECISION_EXPIRED);
        }

        Product product = productRepository.findByIdForUpdate(degradedCase.getProduct().getId())
                .orElseThrow(() -> new AppException(ErrorCode.PRODUCT_NOT_FOUND));

        BigDecimal paidAmount;
        if (choice == DegradedItemChoice.FULL_COMPENSATION) {
            paidAmount = degradedCase.getCompensationAmount();
            product.setStatus(ProductStatus.PLATFORM_OWNED);
        } else {
            BigDecimal rate = product.getConsignmentReceipt().getDegradedCompensationRate();
            paidAmount = degradedCase.getCompensationAmount()
                    .multiply(rate)
                    .setScale(2, RoundingMode.HALF_UP);
            product.setStatus(ProductStatus.WITHDRAWN);
        }
        productRepository.save(product);

        Instant decidedAt = Instant.now();
        degradedCase.setChoice(choice);
        degradedCase.setPaidAmount(paidAmount);
        degradedCase.setDecidedAt(decidedAt);
        if (choice == DegradedItemChoice.PARTIAL_WITH_ITEM_BACK) {
            degradedCase.setPickupDeadline(decidedAt.plus(Duration.ofDays(counterPickupDays())));
        }
        degradedItemCaseRepository.save(degradedCase);

        degradedCompensationService.payout(degradedCase, paidAmount);

        auditLogger.logWarehouseOp(account, product.getWarehouse(), WarehouseAuditGroup.INVENTORY,
                "RESOLVE_DEGRADED_CASE", "DEGRADED_ITEM_CASE", degradedCase.getId().toString(), choice.name(),
                product.getId());

        return toResponse(degradedCase);
    }

    private DegradedItemChoice parseChoice(String value) {
        DegradedItemChoice choice;
        try {
            choice = DegradedItemChoice.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            choice = null;
        }
        if (choice != DegradedItemChoice.FULL_COMPENSATION && choice != DegradedItemChoice.PARTIAL_WITH_ITEM_BACK) {
            throw new BadRequestException("choice phải là FULL_COMPENSATION hoặc PARTIAL_WITH_ITEM_BACK.");
        }
        return choice;
    }

    private DegradedItemCaseResponse toResponse(DegradedItemCase degradedCase) {
        DegradedCompensationCalculator.Breakdown basis = compensationBasis(degradedCase);
        return DegradedItemCaseResponse.builder()
                .id(degradedCase.getId().toString())
                .productId(degradedCase.getProduct().getId())
                .choice(degradedCase.getChoice().name())
                .compensationAmount(degradedCase.getCompensationAmount())
                .basePrice(basis == null ? null : basis.basePrice())
                .commissionRate(basis == null ? null : basis.commissionRate())
                .paidAmount(degradedCase.getPaidAmount())
                .decidedAt(degradedCase.getDecidedAt())
                .build();
    }

    @Override
    public DegradedItemCaseDetailResponse getMine(Account account, UUID id) {
        DegradedItemCase degradedCase = degradedItemCaseRepository.findDetailById(id)
                .orElseThrow(() -> new AppException(ErrorCode.DEGRADED_ITEM_CASE_NOT_FOUND));

        authorizeRead(account, degradedCase);
        return toDetailResponse(degradedCase);
    }

    private void authorizeRead(Account account, DegradedItemCase degradedCase) {
        switch (account.getRole()) {
            case MODERATOR -> {
                if (account.getWarehouse() == null) {
                    throw new AppException(ErrorCode.MODERATOR_NO_WAREHOUSE);
                }
                if (!degradedCase.getProduct().getWarehouse().getId().equals(account.getWarehouse().getId())) {
                    throw new AppException(ErrorCode.DEGRADED_ITEM_CASE_FORBIDDEN);
                }
            }
            case MEMBER -> {
                if (!degradedCase.getProduct().getMember().getId().equals(account.getId())) {
                    throw new AppException(ErrorCode.DEGRADED_ITEM_CASE_FORBIDDEN);
                }
            }
            default -> throw new AppException(ErrorCode.DEGRADED_ITEM_CASE_FORBIDDEN);
        }
    }

    @Override
    public List<DegradedItemCaseDetailResponse> listMine(Account account, String status) {
        DegradedItemCaseStatus parsed = StringUtils.hasText(status) ? parseStatus(status) : null;

        return degradedItemCaseRepository.findDetailsByMember(
                        account.getId(),
                        parsed == DegradedItemCaseStatus.PENDING_DECISION,
                        parsed == DegradedItemCaseStatus.DECIDED).stream()
                .map(this::toDetailResponse)
                .toList();
    }

    @Override
    public List<DegradedItemCaseDetailResponse> listByWarehouse(Account moderator, String status) {
        if (moderator.getWarehouse() == null) {
            throw new AppException(ErrorCode.MODERATOR_NO_WAREHOUSE);
        }
        DegradedItemCaseStatus parsed = StringUtils.hasText(status) ? parseStatus(status) : null;

        return degradedItemCaseRepository.findDetailsByWarehouse(
                        moderator.getWarehouse().getId(),
                        parsed == DegradedItemCaseStatus.PENDING_DECISION,
                        parsed == DegradedItemCaseStatus.DECIDED).stream()
                .map(this::toDetailResponse)
                .toList();
    }

    /**
     * Giá gốc + hoa hồng đã dùng tính compensationAmount. Ca mở từ B56 có snapshot. Ca cũ hơn thì tính lại
     * từ dữ liệu hiện có (STORAGE: giá + kỳ hiện tại của món; RETURN_SHIPPING: món trong đơn bị trả) và chỉ
     * trả về khi ra đúng compensationAmount — giá/kỳ đã đổi thì trả null chứ không hiện một phép tính sai.
     */
    private DegradedCompensationCalculator.Breakdown compensationBasis(DegradedItemCase c) {
        if (c.getBasePrice() != null && c.getCommissionRate() != null) {
            return new DegradedCompensationCalculator.Breakdown(
                    c.getBasePrice(), c.getCommissionRate(), c.getCompensationAmount());
        }
        DegradedItemCaseSource source = c.resolvedSource();
        Product product = c.getProduct();
        OrderItem orderItem = null;
        if (source == DegradedItemCaseSource.RETURN_SHIPPING) {
            ReturnRequest returnRequest = c.getReturnRequest();
            if (returnRequest == null || returnRequest.getOrder() == null) {
                return null;
            }
            orderItem = orderItemRepository.findAllByOrder_Id(returnRequest.getOrder().getId()).stream()
                    .filter(oi -> oi.getProduct() != null && product.getId().equals(oi.getProduct().getId()))
                    .findFirst()
                    .orElse(null);
            if (orderItem == null || orderItem.getPriceAtOrder() == null
                    || orderItem.getCommissionRateApplied() == null) {
                return null;
            }
        } else if (product.getConsignmentReceipt() == null || product.getCurrentPrice() == null) {
            return null;
        }
        DegradedCompensationCalculator.Breakdown recomputed =
                DegradedCompensationCalculator.breakdown(source, product, orderItem);
        if (recomputed.commissionRate() == null || c.getCompensationAmount() == null
                || recomputed.amount().compareTo(c.getCompensationAmount()) != 0) {
            return null;
        }
        return recomputed;
    }

    private DegradedItemCaseStatus parseStatus(String status) {
        try {
            return DegradedItemCaseStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("status phải là PENDING_DECISION hoặc DECIDED.");
        }
    }

    private DegradedItemCaseDetailResponse toDetailResponse(DegradedItemCase c) {
        ReturnRequest returnRequest = c.getReturnRequest();

        // Copy ra List thường: c.getPhotos() là PersistentBag lazy, để nguyên thì Jackson đọc nó sau khi
        // transaction đã đóng (open-in-view tắt) → LazyInitializationException.
        List<String> photos = returnRequest == null || !c.getPhotos().isEmpty() ? List.copyOf(c.getPhotos())
                : returnRequestPhotoRepository
                        .findAllByReturnRequest_IdOrderByIdAsc(returnRequest.getId()).stream()
                        // Chỉ ảnh bằng chứng kiểm hàng của Moderator, không gộp ảnh người mua gửi.
                        .filter(p -> p.getSource() == ReturnPhotoSource.MODERATOR)
                        .map(ReturnRequestPhoto::getImageUrl)
                        .toList();

        DegradedCompensationCalculator.Breakdown basis = compensationBasis(c);

        return DegradedItemCaseDetailResponse.builder()
                .id(c.getId().toString())
                .productId(c.getProduct().getId())
                .productName(c.getProduct().getName())
                .photos(photos)
                .reason(returnRequest == null ? null : returnRequest.getReason())
                .moderatorNote(c.getNotes() != null || returnRequest == null ? c.getNotes() : returnRequest.getConditionNote())
                .compensationAmount(c.getCompensationAmount())
                .basePrice(basis == null ? null : basis.basePrice())
                .commissionRate(basis == null ? null : basis.commissionRate())
                .degradedCompensationRate(c.getProduct().getConsignmentReceipt().getDegradedCompensationRate())
                .paidAmount(c.getPaidAmount())
                .receivedAt(c.getCreatedAt())
                .decidedAt(c.getDecidedAt())
                .decisionDeadline(c.getDecisionDeadline())
                .pickupDeadline(c.getPickupDeadline())
                .source(c.resolvedSource().name())
                .autoDecided(c.getChoice() == DegradedItemChoice.UNCLAIMED)
                .pickedUpAt(c.getPickedUpAt())
                .status(c.getChoice() == null
                        ? DegradedItemCaseStatus.PENDING_DECISION.name()
                        : DegradedItemCaseStatus.DECIDED.name())
                .decision(c.getChoice() == null ? null : c.getChoice().name())
                .build();
    }
}
