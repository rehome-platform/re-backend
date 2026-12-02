package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.entity.enums.NotificationType;

import com.rehome.rehome.component.AuditLogger;
import com.rehome.rehome.component.ReceiptClauseRenderer;
import com.rehome.rehome.entity.enums.QueueType;
import com.rehome.rehome.entity.enums.ReConsignCounterResponseAction;
import com.rehome.rehome.entity.enums.ReConsignNegotiationAction;
import com.rehome.rehome.entity.enums.ReConsignStatus;
import com.rehome.rehome.entity.enums.WarehouseAuditGroup;
import com.rehome.rehome.constant.SystemConfigKeys;
import com.rehome.rehome.dto.request.DecideEndOfTermRequest;
import com.rehome.rehome.dto.request.ReConsignCounterOfferRequest;
import com.rehome.rehome.dto.request.ReConsignCounterResponseRequest;
import com.rehome.rehome.dto.request.ReConsignDeclineRequest;
import com.rehome.rehome.dto.request.ReConsignTermsRequest;
import com.rehome.rehome.dto.response.DecideEndOfTermResponse;
import com.rehome.rehome.dto.response.PendingReConsignResponse;
import com.rehome.rehome.dto.response.PendingReConsignResponse.NegotiationHistoryItem;
import com.rehome.rehome.dto.response.ReConsignCounterOfferResponse;
import com.rehome.rehome.dto.response.ReConsignTermsResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.auth.ModeratorProfile;
import com.rehome.rehome.entity.enums.EndOfTermChoice;
import com.rehome.rehome.entity.enums.AccountStatus;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.marketplace.ConsignmentReceipt;
import com.rehome.rehome.entity.marketplace.EndOfTermDecision;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.QueueItem;
import com.rehome.rehome.entity.marketplace.ReConsignNegotiationHistory;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.ConsignmentReceiptRepository;
import com.rehome.rehome.repository.EndOfTermDecisionRepository;
import com.rehome.rehome.repository.ProductRepository;
import com.rehome.rehome.repository.QueueItemRepository;
import com.rehome.rehome.repository.ModeratorProfileRepository;
import com.rehome.rehome.repository.ReConsignNegotiationHistoryRepository;
import com.rehome.rehome.service.ContentModerationService;
import com.rehome.rehome.service.EndOfTermDecisionService;
import com.rehome.rehome.service.QueueService;
import com.rehome.rehome.service.SystemConfigReader;
import com.rehome.rehome.util.NotificationFormatting;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EndOfTermDecisionServiceImpl implements EndOfTermDecisionService {
    private final com.rehome.rehome.component.BusinessNotifications businessNotifications;

    private final AuditLogger auditLogger;
    private final EndOfTermDecisionRepository decisionRepository;
    private final ProductRepository productRepository;
    private final ConsignmentReceiptRepository consignmentReceiptRepository;
    private final ReConsignNegotiationHistoryRepository negotiationHistoryRepository;
    private final ReceiptClauseRenderer receiptClauseRenderer;
    private final SystemConfigReader systemConfigReader;
    private final QueueService queueService;
    private final AccountRepository accountRepository;
    private final QueueItemRepository queueItemRepository;
    private final ModeratorProfileRepository moderatorProfileRepository;
    private final ContentModerationService contentModerationService;
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Override
    @Transactional
    public EndOfTermDecision createDecision(Product product, Instant now) {
        return decisionRepository.findFirstByProduct_IdAndDecisionIsNullOrderByDeadlineDesc(product.getId())
                .orElseGet(() -> {
                    int days = systemConfigReader.getInt(SystemConfigKeys.END_OF_TERM_DECISION_DAYS,
                            SystemConfigKeys.DEFAULT_END_OF_TERM_DECISION_DAYS);
                    Instant deadline = now.plus(Duration.ofDays(days));

                    product.setUnclaimedDecisionDeadline(deadline);
                    productRepository.save(product);

                    businessNotifications.product(product, NotificationType.TERM_EXPIRY, "Món ký gửi đã hết kỳ",
                            "Vui lòng chọn nhận lại hoặc ký gửi lại trước hạn "
                                    + NotificationFormatting.deadline(deadline) + ".");
                    return decisionRepository.save(EndOfTermDecision.builder()
                            .product(product)
                            .deadline(deadline)
                            .build());
                });
    }

    @Override
    @Transactional
    public DecideEndOfTermResponse decide(Account account, UUID decisionId, DecideEndOfTermRequest request) {

        if (account.getRole() != Role.MEMBER) {
            throw new AppException(ErrorCode.NOT_MEMBER_ACCOUNT);
        }

        EndOfTermChoice choice = request.getDecision();
        if (choice != EndOfTermChoice.TAKE_BACK && choice != EndOfTermChoice.RE_CONSIGN) {
            throw new AppException(ErrorCode.INVALID_DECISION);
        }

        EndOfTermDecision decision = decisionRepository.findByIdForUpdate(decisionId)
                .orElseThrow(() -> new AppException(ErrorCode.END_OF_TERM_DECISION_NOT_FOUND));

        Product product = decision.getProduct();

        if (!product.getMember().getId().equals(account.getId())) {
            throw new AppException(ErrorCode.END_OF_TERM_DECISION_FORBIDDEN);
        }

        if (decision.getDecision() == EndOfTermChoice.UNCLAIMED) {
            throw new AppException(ErrorCode.DECISION_EXPIRED);
        }
        if (decision.getDecision() != null) {
            throw new AppException(ErrorCode.END_OF_TERM_DECISION_ALREADY_DECIDED);
        }

        Instant now = Instant.now();
        if (now.isAfter(decision.getDeadline())) {
            throw new AppException(ErrorCode.DECISION_EXPIRED);
        }

        if (choice == EndOfTermChoice.TAKE_BACK) {
            product.setStatus(ProductStatus.WITHDRAWN);
            productRepository.save(product);
        } else {
            decision.setReConsignStatus(ReConsignStatus.AWAITING_PRICE);
        }

        decision.setDecision(choice);
        decision.setDecidedAt(now);
        decisionRepository.save(decision);

        auditLogger.logWarehouseOp(account, product.getWarehouse(), WarehouseAuditGroup.INVENTORY,
                "END_OF_TERM_DECISION", "END_OF_TERM_DECISION", decision.getId().toString(), choice.name(),
                product.getId());

        return new DecideEndOfTermResponse(choice, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PendingReConsignResponse> listPendingPricing(Account moderator) {
        requireWarehouse(moderator);
        UUID warehouseId = moderator.getWarehouse().getId();
        int moderatorResponseDays = systemConfigReader.getInt(SystemConfigKeys.RE_CONSIGN_MODERATOR_RESPONSE_DAYS,
                SystemConfigKeys.DEFAULT_RE_CONSIGN_MODERATOR_RESPONSE_DAYS);
        int maxCounterRounds = systemConfigReader.getInt(SystemConfigKeys.RE_CONSIGN_MAX_COUNTER_ROUNDS,
                SystemConfigKeys.DEFAULT_RE_CONSIGN_MAX_COUNTER_ROUNDS);
        Instant now = Instant.now();

        List<PendingReConsignResponse> result = new ArrayList<>();

        decisionRepository.findPendingPricingByWarehouse(warehouseId).forEach(d -> {
            Product p = d.getProduct();
            PendingReConsignResponse row = new PendingReConsignResponse();
            row.setDecisionId(d.getId());
            row.setProductId(p.getId());
            row.setProductName(p.getName());
            row.setCurrentPrice(p.getCurrentPrice());
            row.setPreviousAgreedPrice(p.getConsignmentReceipt().getAgreedPrice());
            row.setDecidedAt(d.getDecidedAt());
            row.setReConsignStatus(ReConsignStatus.AWAITING_PRICE);
            populateNegotiationInfo(row, d, maxCounterRounds);
            result.add(row);
        });

        decisionRepository.findCounterOfferedByWarehouse(warehouseId).forEach(d -> {
            Product p = d.getProduct();
            Instant responseDeadline = d.getCounteredAt() == null ? null
                    : d.getCounteredAt().plus(Duration.ofDays(moderatorResponseDays));
            PendingReConsignResponse row = new PendingReConsignResponse();
            row.setDecisionId(d.getId());
            row.setProductId(p.getId());
            row.setProductName(p.getName());
            row.setCurrentPrice(p.getCurrentPrice());
            row.setPreviousAgreedPrice(d.getNewReceipt().getAgreedPrice());
            row.setDecidedAt(d.getDecidedAt());
            row.setReConsignStatus(ReConsignStatus.COUNTER_OFFERED);
            row.setMemberCounterPrice(d.getMemberCounterPrice());
            row.setMemberCounterNote(d.getMemberCounterNote());
            row.setCounteredAt(d.getCounteredAt());
            row.setModeratorResponseDeadline(responseDeadline);
            row.setOverdue(responseDeadline != null && now.isAfter(responseDeadline));
            populateNegotiationInfo(row, d, maxCounterRounds);
            result.add(row);
        });

        populateQueueClaimInfo(result);
        return result;
    }

    private void populateQueueClaimInfo(List<PendingReConsignResponse> rows) {
        List<String> decisionIds = rows.stream().map(PendingReConsignResponse::getDecisionId)
                .filter(java.util.Objects::nonNull).map(UUID::toString).toList();
        if (decisionIds.isEmpty()) return;

        Map<String, QueueItem> queueItemsByRefId = queueItemRepository
                .findByTypeAndRefIdIn(QueueType.RECONSIGN_COUNTER, decisionIds).stream()
                .collect(Collectors.toMap(QueueItem::getRefId, item -> item, (first, ignored) -> first));
        List<UUID> claimedModeratorIds = queueItemsByRefId.values().stream()
                .map(QueueItem::getClaimedBy).filter(java.util.Objects::nonNull)
                .map(Account::getId).distinct().toList();
        Map<UUID, String> moderatorNames = claimedModeratorIds.isEmpty() ? Map.of()
                : moderatorProfileRepository.findAllByAccountIdIn(claimedModeratorIds).stream()
                        .collect(Collectors.toMap(ModeratorProfile::getAccountId,
                                ModeratorProfile::getFullName, (first, ignored) -> first));

        for (PendingReConsignResponse row : rows) {
            if (row.getDecisionId() == null) continue;
            QueueItem queueItem = queueItemsByRefId.get(row.getDecisionId().toString());
            if (queueItem == null) continue;
            row.setQueueItemId(queueItem.getId());
            Account claimedBy = queueItem.getClaimedBy();
            row.setClaimedBy(claimedBy == null ? null : claimedBy.getId().toString());
            row.setClaimedByName(claimedBy == null ? null : moderatorNames.get(claimedBy.getId()));
        }
    }

    @Override
    @Transactional
    public ReConsignTermsResponse setReConsignTerms(Account moderator, UUID decisionId,
                                                    ReConsignTermsRequest request) {
        requireWarehouse(moderator);

        EndOfTermDecision decision = decisionRepository.findByIdForUpdate(decisionId)
                .orElseThrow(() -> new AppException(ErrorCode.END_OF_TERM_DECISION_NOT_FOUND));

        Product product = decision.getProduct();

        if (!product.getWarehouse().getId().equals(moderator.getWarehouse().getId())) {
            throw new AppException(ErrorCode.END_OF_TERM_DECISION_FORBIDDEN);
        }
        if (decision.getDecision() != EndOfTermChoice.RE_CONSIGN) {
            throw new AppException(ErrorCode.RE_CONSIGN_NOT_REQUESTED);
        }
        if (decision.getNewReceipt() != null) {
            throw new AppException(ErrorCode.RE_CONSIGN_TERMS_ALREADY_SET);
        }

        ConsignmentReceipt old = product.getConsignmentReceipt();

        BigDecimal agreedPrice = request.getAgreedPrice().setScale(2, RoundingMode.HALF_UP);
        BigDecimal floorPriceRatio = systemConfigReader.getDecimal(SystemConfigKeys.FLOOR_PRICE_RATIO,
                SystemConfigKeys.DEFAULT_FLOOR_PRICE_RATIO);
        BigDecimal floorPrice = agreedPrice.multiply(floorPriceRatio).setScale(2, RoundingMode.HALF_UP);
        if (floorPrice.signum() <= 0 || floorPrice.compareTo(agreedPrice) > 0) {
            throw new AppException(ErrorCode.INVALID_FLOOR_PRICE);
        }

        int termLengthDays = request.getTermLengthDays() != null
                ? request.getTermLengthDays()
                : systemConfigReader.getInt(SystemConfigKeys.TERM_LENGTH_DAYS,
                        SystemConfigKeys.DEFAULT_TERM_LENGTH_DAYS);
        int maxRenewals = request.getMaxRenewals() != null
                ? request.getMaxRenewals()
                : systemConfigReader.getInt(SystemConfigKeys.MAX_RENEWALS,
                        SystemConfigKeys.DEFAULT_MAX_RENEWALS);
        BigDecimal commissionRateTerm1 = request.getCommissionRateTerm1() != null
                ? request.getCommissionRateTerm1()
                : systemConfigReader.getDecimal(SystemConfigKeys.COMMISSION_RATE_TERM1,
                        SystemConfigKeys.DEFAULT_COMMISSION_RATE_TERM1);
        BigDecimal commissionRateTerm2 = request.getCommissionRateTerm2() != null
                ? request.getCommissionRateTerm2()
                : systemConfigReader.getDecimal(SystemConfigKeys.COMMISSION_RATE_TERM2,
                        SystemConfigKeys.DEFAULT_COMMISSION_RATE_TERM2);
        BigDecimal commissionRateTerm3 = request.getCommissionRateTerm3() != null
                ? request.getCommissionRateTerm3()
                : systemConfigReader.getDecimal(SystemConfigKeys.COMMISSION_RATE_TERM3,
                        SystemConfigKeys.DEFAULT_COMMISSION_RATE_TERM3);

        ConsignmentReceipt newReceiptDraft = ConsignmentReceipt.builder()
                .receiptNo(generateReceiptNo())
                .consignmentForm(old.getConsignmentForm())
                .member(old.getMember())
                .moderator(moderator)
                .warehouse(old.getWarehouse())
                .conditionNote(StringUtils.hasText(request.getConditionNote())
                        ? request.getConditionNote().trim() : old.getConditionNote())
                .moderatorNote(StringUtils.hasText(request.getModeratorNote())
                        ? request.getModeratorNote().trim() : null)
                .agreedPrice(agreedPrice)
                .floorPrice(floorPrice)
                .termLengthDays(termLengthDays)
                .maxRenewals(maxRenewals)
                .freeWithdrawalWindowDays(systemConfigReader.getInt(SystemConfigKeys.FREE_WITHDRAWAL_WINDOW_DAYS,
                        SystemConfigKeys.DEFAULT_FREE_WITHDRAWAL_WINDOW_DAYS))
                .commissionRateTerm1(commissionRateTerm1)
                .commissionRateTerm2(commissionRateTerm2)
                .commissionRateTerm3(commissionRateTerm3)
                .withdrawalFee(systemConfigReader.getDecimal(SystemConfigKeys.WITHDRAWAL_FEE,
                        SystemConfigKeys.DEFAULT_WITHDRAWAL_FEE))
                .degradedCompensationRate(systemConfigReader.getDecimal(SystemConfigKeys.DEGRADED_COMPENSATION_RATE,
                        SystemConfigKeys.DEFAULT_DEGRADED_COMPENSATION_RATE))
                .confirmedAt(null)
                .build();
        newReceiptDraft.setClausesSnapshot(receiptClauseRenderer.render(newReceiptDraft));
        ConsignmentReceipt newReceipt = consignmentReceiptRepository.save(newReceiptDraft);

        Instant now = Instant.now();
        int confirmDays = systemConfigReader.getInt(SystemConfigKeys.RE_CONSIGN_CONFIRM_DAYS,
                SystemConfigKeys.DEFAULT_RE_CONSIGN_CONFIRM_DAYS);
        Instant proposalDeadline = now.plus(Duration.ofDays(confirmDays));

        decision.setNewReceipt(newReceipt);
        decision.setReConsignStatus(ReConsignStatus.PROPOSED);
        decision.setProposalRound(1);
        decision.setCounterRoundsUsed(0);
        decision.setProposalDeadline(proposalDeadline);
        decision.setProposalReminderSentAt(null);
        decisionRepository.save(decision);

        saveHistory(decision, Role.MODERATOR, ReConsignNegotiationAction.PROPOSE, agreedPrice, request.getModeratorNote());

        businessNotifications.product(product, NotificationType.TERM_EXPIRY, "ReHome đã đề xuất giá ký gửi lại",
                "Giá " + NotificationFormatting.vnd(agreedPrice)
                        + ". Vui lòng xác nhận hoặc đề xuất lại trước hạn "
                        + NotificationFormatting.deadline(proposalDeadline) + ".");

        auditLogger.logWarehouseOp(moderator, product.getWarehouse(), WarehouseAuditGroup.INVENTORY,
                "PROPOSE_RECONSIGN_TERMS", "END_OF_TERM_DECISION", decision.getId().toString(), "PROPOSED",
                product.getId());

        return new ReConsignTermsResponse(decision.getId(), newReceipt.getId());
    }

    @Override
    @Transactional
    public ReConsignCounterOfferResponse counterOffer(Account member, UUID decisionId,
                                                      ReConsignCounterOfferRequest request) {
        EndOfTermDecision decision = decisionRepository.findByIdForUpdate(decisionId)
                .orElseThrow(() -> new AppException(ErrorCode.END_OF_TERM_DECISION_NOT_FOUND));

        Product product = decision.getProduct();
        if (!product.getMember().getId().equals(member.getId())) {
            throw new AppException(ErrorCode.END_OF_TERM_DECISION_FORBIDDEN);
        }
        if (decision.getReConsignStatus() != ReConsignStatus.PROPOSED) {
            throw new AppException(ErrorCode.RE_CONSIGN_NOT_PROPOSED);
        }
        if (decision.getModeratorResponse() == ReConsignCounterResponseAction.ACCEPT) {
            throw new AppException(ErrorCode.RE_CONSIGN_COUNTER_LIMIT);
        }
        Instant now = Instant.now();
        if (decision.getProposalDeadline() != null && now.isAfter(decision.getProposalDeadline())) {
            throw new AppException(ErrorCode.RE_CONSIGN_PROPOSAL_EXPIRED);
        }
        int maxCounterRounds = systemConfigReader.getInt(SystemConfigKeys.RE_CONSIGN_MAX_COUNTER_ROUNDS,
                SystemConfigKeys.DEFAULT_RE_CONSIGN_MAX_COUNTER_ROUNDS);
        if (decision.getCounterRoundsUsed() >= maxCounterRounds) {
            throw new AppException(ErrorCode.RE_CONSIGN_COUNTER_LIMIT);
        }
        if (request.getPrice() == null || request.getPrice().compareTo(new BigDecimal("10000")) < 0) {
            throw new AppException(ErrorCode.INVALID_PRICE);
        }
        contentModerationService.check(member.getId(), "RE_CONSIGN_COUNTER_OFFER", request.getNote());

        BigDecimal price = request.getPrice().setScale(2, RoundingMode.HALF_UP);
        decision.setReConsignStatus(ReConsignStatus.COUNTER_OFFERED);
        decision.setMemberCounterPrice(price);
        decision.setMemberCounterNote(request.getNote());
        decision.setCounteredAt(now);
        decision.setCounterRoundsUsed(decision.getCounterRoundsUsed() + 1);
        decisionRepository.save(decision);

        saveHistory(decision, Role.MEMBER, ReConsignNegotiationAction.COUNTER_OFFER, price, request.getNote());

        queueService.enqueue(QueueType.RECONSIGN_COUNTER, decision.getId().toString(), product.getWarehouse());
        Account assignedModerator = findEligibleCounterModerator(decision.getCounterModerator(), product.getWarehouse());
        if (assignedModerator == null && decision.getNewReceipt() != null) {
            assignedModerator = findEligibleCounterModerator(decision.getNewReceipt().getModerator(), product.getWarehouse());
        }
        if (assignedModerator != null) {
            queueService.claimForModeratorIfFree(QueueType.RECONSIGN_COUNTER,
                    decision.getId().toString(), assignedModerator);
        }

        auditLogger.logWarehouseOp(member, product.getWarehouse(), WarehouseAuditGroup.INVENTORY,
                "RE_CONSIGN_COUNTER_OFFER", "END_OF_TERM_DECISION", decision.getId().toString(),
                "COUNTER_OFFERED", product.getId());

        return new ReConsignCounterOfferResponse(decision.getId(), ReConsignStatus.COUNTER_OFFERED,
                decision.getCounterRoundsUsed(), maxCounterRounds);
    }

    @Override
    @Transactional
    public DecideEndOfTermResponse decline(Account member, UUID decisionId, ReConsignDeclineRequest request) {
        EndOfTermDecision decision = decisionRepository.findByIdForUpdate(decisionId)
                .orElseThrow(() -> new AppException(ErrorCode.END_OF_TERM_DECISION_NOT_FOUND));

        Product product = decision.getProduct();
        if (!product.getMember().getId().equals(member.getId())) {
            throw new AppException(ErrorCode.END_OF_TERM_DECISION_FORBIDDEN);
        }
        ReConsignStatus status = decision.getReConsignStatus();
        if (status != ReConsignStatus.PROPOSED && status != ReConsignStatus.COUNTER_OFFERED) {
            throw new AppException(ErrorCode.RE_CONSIGN_NOT_PROPOSED);
        }
        Instant now = Instant.now();
        voidDraftReceipt(decision.getNewReceipt(), "Member không đồng ý ký gửi lại", now);

        decision.setReConsignStatus(ReConsignStatus.DECLINED);
        decision.setDeclinedAt(now);
        decision.setDeclineReason(request.getReason());
        decision.setDecision(EndOfTermChoice.TAKE_BACK);
        decision.setDecidedAt(now);
        decisionRepository.save(decision);

        product.setStatus(ProductStatus.WITHDRAWN);
        productRepository.save(product);

        saveHistory(decision, Role.MEMBER, ReConsignNegotiationAction.DECLINE, null, request.getReason());

        queueService.dequeue(QueueType.RECONSIGN_COUNTER, decision.getId().toString());

        businessNotifications.product(product, NotificationType.TERM_EXPIRY, "Đã chuyển sang nhận lại hàng",
                "bạn đã không đồng ý đề xuất ký gửi lại, vui lòng đến kho nhận lại hàng.");
        notifyWarehouseModerators(product.getWarehouse(), NotificationType.QUEUE_TASK,
                "Member không đồng ý ký gửi lại",
                "Món \"" + product.getName() + "\" chuyển sang nhận lại, không cần xử lý thêm giá.");

        auditLogger.logWarehouseOp(member, product.getWarehouse(), WarehouseAuditGroup.INVENTORY,
                "RE_CONSIGN_DECLINE", "END_OF_TERM_DECISION", decision.getId().toString(), "DECLINED",
                product.getId());

        return new DecideEndOfTermResponse(EndOfTermChoice.TAKE_BACK, null);
    }

    @Override
    @Transactional
    public ReConsignTermsResponse counterResponse(Account moderator, UUID decisionId,
                                                  ReConsignCounterResponseRequest request) {
        requireWarehouse(moderator);

        EndOfTermDecision decision = decisionRepository.findByIdForUpdate(decisionId)
                .orElseThrow(() -> new AppException(ErrorCode.END_OF_TERM_DECISION_NOT_FOUND));

        Product product = decision.getProduct();
        if (!product.getWarehouse().getId().equals(moderator.getWarehouse().getId())) {
            throw new AppException(ErrorCode.END_OF_TERM_DECISION_FORBIDDEN);
        }
        if (decision.getReConsignStatus() != ReConsignStatus.COUNTER_OFFERED) {
            throw new AppException(ErrorCode.RE_CONSIGN_NOT_COUNTERED);
        }
        queueService.requireNotClaimedByOther(QueueType.RECONSIGN_COUNTER, decisionId.toString(), moderator);

        ConsignmentReceipt draft = decision.getNewReceipt();
        ReConsignCounterResponseAction action = request.getAction();

        if (action == ReConsignCounterResponseAction.KEEP) {
            if (!StringUtils.hasText(request.getNote())) {
                throw new com.rehome.rehome.exception.BadRequestException("Cần nêu lý do khi giữ nguyên giá.");
            }
        } else {
            BigDecimal agreedPrice = action == ReConsignCounterResponseAction.ACCEPT
                    ? decision.getMemberCounterPrice()
                    : request.getAgreedPrice();
            if (agreedPrice == null || agreedPrice.signum() <= 0) {
                throw new AppException(ErrorCode.INVALID_PRICE);
            }
            agreedPrice = agreedPrice.setScale(2, RoundingMode.HALF_UP);
            BigDecimal ratio = systemConfigReader.getDecimal(SystemConfigKeys.FLOOR_PRICE_RATIO,
                    SystemConfigKeys.DEFAULT_FLOOR_PRICE_RATIO);
            BigDecimal floorPrice = agreedPrice.multiply(ratio).setScale(2, RoundingMode.HALF_UP);
            if (floorPrice.signum() <= 0 || floorPrice.compareTo(agreedPrice) > 0) {
                throw new AppException(ErrorCode.INVALID_FLOOR_PRICE);
            }
            draft.setAgreedPrice(agreedPrice);
            draft.setFloorPrice(floorPrice);
            draft.setClausesSnapshot(receiptClauseRenderer.render(draft));
        }
        consignmentReceiptRepository.save(draft);

        Instant now = Instant.now();
        int confirmDays = systemConfigReader.getInt(SystemConfigKeys.RE_CONSIGN_CONFIRM_DAYS,
                SystemConfigKeys.DEFAULT_RE_CONSIGN_CONFIRM_DAYS);

        decision.setModeratorResponse(action);
        decision.setModeratorResponseNote(request.getNote());
        decision.setRespondedAt(now);
        if (action != ReConsignCounterResponseAction.ACCEPT) {
            decision.setCounterModerator(moderator);
        }
        decision.setReConsignStatus(ReConsignStatus.PROPOSED);
        decision.setProposalRound(decision.getProposalRound() == null ? 1 : decision.getProposalRound() + 1);
        decision.setProposalDeadline(now.plus(Duration.ofDays(confirmDays)));
        decision.setProposalReminderSentAt(null);
        decisionRepository.save(decision);

        ReConsignNegotiationAction historyAction = switch (action) {
            case ACCEPT -> ReConsignNegotiationAction.ACCEPT;
            case REPROPOSE -> ReConsignNegotiationAction.REPROPOSE;
            case KEEP -> ReConsignNegotiationAction.KEEP;
        };
        saveHistory(decision, Role.MODERATOR, historyAction, draft.getAgreedPrice(), request.getNote());

        queueService.dequeue(QueueType.RECONSIGN_COUNTER, decision.getId().toString());

        businessNotifications.product(product, NotificationType.TERM_EXPIRY, "ReHome phản hồi giá bạn đề xuất",
                "Giá hiện tại " + NotificationFormatting.vnd(draft.getAgreedPrice())
                        + ". Vui lòng xác nhận hoặc đề xuất lại trước hạn "
                        + NotificationFormatting.deadline(decision.getProposalDeadline()) + ".");

        auditLogger.logWarehouseOp(moderator, product.getWarehouse(), WarehouseAuditGroup.INVENTORY,
                "RE_CONSIGN_COUNTER_RESPONSE", "END_OF_TERM_DECISION", decision.getId().toString(),
                action.name(), product.getId());

        return new ReConsignTermsResponse(decision.getId(), draft.getId());
    }

    private void voidDraftReceipt(ConsignmentReceipt draft, String reason, Instant now) {
        if (draft == null) return;
        draft.setStatus(com.rehome.rehome.entity.enums.ReceiptStatus.VOIDED);
        draft.setVoidReason(reason);
        draft.setVoidedAt(now);
        consignmentReceiptRepository.save(draft);
    }

    private void saveHistory(EndOfTermDecision decision, Role actor, ReConsignNegotiationAction action,
                             BigDecimal price, String note) {
        negotiationHistoryRepository.save(ReConsignNegotiationHistory.builder()
                .decision(decision)
                .actor(actor)
                .action(action)
                .price(price)
                .note(note)
                .build());
    }

    private Account findEligibleCounterModerator(Account candidate, Warehouse warehouse) {
        if (candidate == null || candidate.getId() == null || warehouse == null || warehouse.getId() == null) {
            return null;
        }
        return accountRepository.findWithWarehouseById(candidate.getId())
                .filter(account -> account.getRole() == Role.MODERATOR
                        && account.getStatus() == AccountStatus.ACTIVE
                        && account.getWarehouse() != null
                        && warehouse.getId().equals(account.getWarehouse().getId()))
                .orElse(null);
    }

    private void populateNegotiationInfo(PendingReConsignResponse row, EndOfTermDecision decision,
                                         int maxCounterRounds) {
        row.setCounterRoundsUsed(decision.getCounterRoundsUsed());
        row.setMaxCounterRounds(maxCounterRounds);
        row.setProposalDeadline(decision.getProposalDeadline());
        row.setNewReceiptId(decision.getNewReceipt() == null ? null : decision.getNewReceipt().getId());
        row.setNegotiationHistory(negotiationHistoryRepository
                .findByDecision_IdOrderByCreatedAtAsc(decision.getId()).stream()
                .map(history -> new NegotiationHistoryItem(history.getActor(), history.getAction(),
                        history.getPrice(), history.getNote(), history.getCreatedAt()))
                .toList());
    }

    private void notifyWarehouseModerators(Warehouse warehouse, NotificationType type, String title, String message) {
        if (warehouse == null) return;
        for (Account moderator : accountRepository.findByRoleAndWarehouse_Id(Role.MODERATOR, warehouse.getId())) {
            businessNotifications.withoutTarget(moderator, type, title, message);
        }
    }

    private void requireWarehouse(Account moderator) {
        if (moderator == null || moderator.getWarehouse() == null) {
            throw new AppException(ErrorCode.MODERATOR_NO_WAREHOUSE);
        }
    }

    private static BigDecimal orDefault(BigDecimal value, BigDecimal fallback) {
        return value != null ? value : fallback;
    }

    private String generateReceiptNo() {
        return "KG-%d-%06d".formatted(
                Year.now(VN_ZONE).getValue(),
                consignmentReceiptRepository.nextReceiptSequence());
    }
}
