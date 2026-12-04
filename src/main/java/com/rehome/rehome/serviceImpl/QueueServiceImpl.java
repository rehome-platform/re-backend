package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.dto.response.QueueClaimResponse;
import com.rehome.rehome.dto.response.QueueItemResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.auth.OrganizationLegalChangeRequest;
import com.rehome.rehome.entity.auth.OrganizationProfile;
import com.rehome.rehome.entity.enums.QueueType;
import com.rehome.rehome.entity.enums.NotificationTargetType;
import com.rehome.rehome.entity.enums.NotificationType;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.component.BusinessNotifications;
import com.rehome.rehome.entity.auth.MemberProfile;
import com.rehome.rehome.entity.marketplace.ConsignmentForm;
import com.rehome.rehome.entity.marketplace.CommunityPost;
import com.rehome.rehome.entity.marketplace.Campaign;
import com.rehome.rehome.entity.marketplace.Donation;
import com.rehome.rehome.entity.marketplace.EndOfTermDecision;
import com.rehome.rehome.entity.marketplace.ItemWithdrawalRequest;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.ProductPhoto;
import com.rehome.rehome.entity.marketplace.QueueItem;
import com.rehome.rehome.entity.marketplace.ReturnRequest;
import com.rehome.rehome.entity.marketplace.ViolationReport;
import com.rehome.rehome.entity.enums.ViolationTargetType;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.mapper.OrganizationLegalChangeMapper;
import com.rehome.rehome.repository.ConsignmentFormRepository;
import com.rehome.rehome.repository.CommunityPostRepository;
import com.rehome.rehome.repository.CampaignRepository;
import com.rehome.rehome.repository.DonationRepository;
import com.rehome.rehome.repository.EndOfTermDecisionRepository;
import com.rehome.rehome.repository.ItemWithdrawalRequestRepository;
import com.rehome.rehome.repository.MemberProfileRepository;
import com.rehome.rehome.repository.OrderItemRepository;
import com.rehome.rehome.repository.OrderRepository;
import com.rehome.rehome.repository.OrganizationLegalChangeRequestRepository;
import com.rehome.rehome.repository.OrganizationProfileRepository;
import com.rehome.rehome.repository.ProductPhotoRepository;
import com.rehome.rehome.repository.QueueItemRepository;
import com.rehome.rehome.repository.ReturnRequestRepository;
import com.rehome.rehome.repository.ViolationReportRepository;
import com.rehome.rehome.service.QueueService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.rehome.rehome.component.AuditLogger;
import com.rehome.rehome.entity.enums.WarehouseAuditGroup;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class QueueServiceImpl implements QueueService {

    private final QueueItemRepository queueItemRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrganizationLegalChangeRequestRepository organizationLegalChangeRequestRepository;
    private final OrganizationLegalChangeMapper organizationLegalChangeMapper;
    private final ReturnRequestRepository returnRequestRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final ConsignmentFormRepository consignmentFormRepository;
    private final OrganizationProfileRepository organizationProfileRepository;
    private final ItemWithdrawalRequestRepository itemWithdrawalRequestRepository;
    private final ProductPhotoRepository productPhotoRepository;
    private final DonationRepository donationRepository;
    private final ViolationReportRepository violationReportRepository;
    private final CommunityPostRepository communityPostRepository;
    private final CampaignRepository campaignRepository;
    private final EndOfTermDecisionRepository endOfTermDecisionRepository;
    private final AuditLogger auditLogger;
    private final ObjectMapper objectMapper;
    private final AccountRepository accountRepository;
    private final BusinessNotifications businessNotifications;

    @Override
    @Transactional
    public List<QueueItemResponse> list(String type, Account moderator) {
        return list(type, null, moderator);
    }

    @Override
    @Transactional
    public List<QueueItemResponse> list(String type, Boolean mine, Account moderator) {
        Warehouse warehouse = requireWarehouse(moderator);
        boolean onlyMine = Boolean.TRUE.equals(mine);
        if (!onlyMine && (type == null || type.isBlank() || "PACKING".equalsIgnoreCase(type.trim()))) {
            for (Order packed : orderRepository.findPackedAwaitingHandover(warehouse)) {
                enqueue(QueueType.PACKING, packed.getId().toString(), warehouse);
            }
        }

        List<QueueItem> items;
        if (type == null || type.isBlank()) {
            items = onlyMine ? queueItemRepository.findAllVisibleClaimedBy(warehouse, moderator)
                    : queueItemRepository.findAllVisible(warehouse);
        } else {
            QueueType queueType = parseType(type);
            if (!onlyMine && queueType == QueueType.RETURN) {
                syncPendingReturnRequests(warehouse);
            } else if (!onlyMine && queueType == QueueType.RETURN_SHIP_BACK) {
                syncPaidReturnShipBacks(warehouse);
            }
            items = onlyMine ? queueItemRepository.findVisibleByTypeClaimedBy(queueType, warehouse, moderator)
                    : queueItemRepository.findVisibleByType(queueType, warehouse);
        }
        return toResponses(items);
    }

    private void syncPendingReturnRequests(Warehouse warehouse) {
        List<String> pendingIds = returnRequestRepository.findPendingIdsByWarehouse(warehouse).stream()
                .map(UUID::toString)
                .toList();
        if (pendingIds.isEmpty()) {
            return;
        }
        Set<String> queuedRefIds = new HashSet<>();
        queueItemRepository.findByTypesAndRefIds(List.of(QueueType.RETURN), pendingIds)
                .forEach(q -> queuedRefIds.add(q.getRefId()));
        for (String refId : pendingIds) {
            if (!queuedRefIds.contains(refId)) {
                enqueue(QueueType.RETURN, refId, warehouse);
            }
        }
    }

    private void syncPaidReturnShipBacks(Warehouse warehouse) {
        List<String> paidIds = returnRequestRepository.findPaidShipBackIdsByWarehouse(warehouse).stream()
                .map(UUID::toString)
                .toList();
        if (paidIds.isEmpty()) {
            return;
        }
        Set<String> queuedRefIds = new HashSet<>();
        queueItemRepository.findByTypesAndRefIds(List.of(QueueType.RETURN_SHIP_BACK), paidIds)
                .forEach(q -> queuedRefIds.add(q.getRefId()));
        for (String refId : paidIds) {
            if (!queuedRefIds.contains(refId)) {
                enqueue(QueueType.RETURN_SHIP_BACK, refId, warehouse);
            }
        }
    }

    private List<QueueItemResponse> toResponses(List<QueueItem> items) {
        List<UUID> packingOrderIds = items.stream()
                .filter(i -> i.getType() == QueueType.PACKING)
                .map(i -> parseUuid(i.getRefId()))
                .filter(Objects::nonNull)
                .toList();

        Map<UUID, Order> ordersById = new HashMap<>();
        Map<UUID, List<OrderItem>> orderItemsByOrderId = new HashMap<>();
        Map<UUID, String> itemNamesByOrderId = new HashMap<>();

        if (!packingOrderIds.isEmpty()) {
            orderRepository.findAllById(packingOrderIds).forEach(o -> ordersById.put(o.getId(), o));
            orderItemRepository.findAllByOrder_IdInOrderByIdAsc(packingOrderIds)
                    .forEach(oi -> orderItemsByOrderId
                            .computeIfAbsent(oi.getOrder().getId(), k -> new ArrayList<>())
                            .add(oi));
            orderItemsByOrderId.forEach((orderId, orderItems) ->
                    itemNamesByOrderId.put(orderId, productNames(orderItems)));
        }

        List<UUID> legalChangeIds = items.stream()
                .filter(i -> i.getType() == QueueType.LEGAL_CHANGE)
                .map(i -> parseUuid(i.getRefId()))
                .filter(Objects::nonNull)
                .toList();

        Map<UUID, OrganizationLegalChangeRequest> legalChangesById = new HashMap<>();
        if (!legalChangeIds.isEmpty()) {
            organizationLegalChangeRequestRepository.findAllById(legalChangeIds)
                    .forEach(r -> legalChangesById.put(r.getId(), r));
        }

        List<UUID> returnRequestIds = items.stream()
                .filter(i -> i.getType() == QueueType.RETURN || i.getType() == QueueType.RETURN_SHIP_BACK)
                .map(i -> parseUuid(i.getRefId()))
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<UUID, ReturnRequest> returnRequestsById = new HashMap<>();
        Map<UUID, Order> returnOrdersById = new HashMap<>();
        Map<UUID, String> sellerNameByOrderId = new HashMap<>();
        Map<UUID, String> buyerNameByOrderId = new HashMap<>();

        if (!returnRequestIds.isEmpty()) {
            returnRequestRepository.findAllById(returnRequestIds)
                    .forEach(r -> returnRequestsById.put(r.getId(), r));

            List<UUID> returnOrderIds = returnRequestsById.values().stream()
                    .map(r -> r.getOrder().getId())
                    .distinct()
                    .toList();

            if (!returnOrderIds.isEmpty()) {
                orderRepository.findAllById(returnOrderIds).forEach(o -> returnOrdersById.put(o.getId(), o));

                Map<UUID, List<OrderItem>> returnOrderItemsByOrderId = new HashMap<>();
                orderItemRepository.findAllByOrder_IdInOrderByIdAsc(returnOrderIds)
                        .forEach(oi -> returnOrderItemsByOrderId
                                .computeIfAbsent(oi.getOrder().getId(), k -> new ArrayList<>())
                                .add(oi));
                returnOrderItemsByOrderId.forEach((orderId, orderItems) ->
                        itemNamesByOrderId.put(orderId, productNames(orderItems)));

                List<UUID> accountIds = new ArrayList<>();
                returnOrdersById.values().forEach(o -> accountIds.add(o.getBuyer().getId()));
                returnOrderItemsByOrderId.values().stream()
                        .filter(list -> !list.isEmpty())
                        .map(list -> list.get(0).getProduct().getMember().getId())
                        .forEach(accountIds::add);

                Map<UUID, String> fullNameByAccountId = new HashMap<>();
                if (!accountIds.isEmpty()) {
                    memberProfileRepository.findAllByAccount_IdIn(accountIds.stream().distinct().toList())
                            .forEach(p -> fullNameByAccountId.put(p.getAccount().getId(), p.getFullName()));
                }

                returnOrdersById.forEach((orderId, order) -> {
                    buyerNameByOrderId.put(orderId, fullNameByAccountId.get(order.getBuyer().getId()));
                    List<OrderItem> orderItems = returnOrderItemsByOrderId.getOrDefault(orderId, List.of());
                    if (!orderItems.isEmpty()) {
                        UUID sellerId = orderItems.get(0).getProduct().getMember().getId();
                        sellerNameByOrderId.put(orderId, fullNameByAccountId.get(sellerId));
                    }
                });
            }
        }

        List<UUID> consignmentFormIds = items.stream()
                .filter(i -> i.getType() == QueueType.FORM_REVIEW || i.getType() == QueueType.INSPECTION)
                .map(i -> parseUuid(i.getRefId()))
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<UUID, ConsignmentForm> formsById = new HashMap<>();
        Map<UUID, String> formMemberNameByAccountId = new HashMap<>();
        if (!consignmentFormIds.isEmpty()) {
            consignmentFormRepository.findAllById(consignmentFormIds).forEach(f -> formsById.put(f.getId(), f));

            List<UUID> memberIds = formsById.values().stream()
                    .map(f -> f.getMember().getId())
                    .distinct()
                    .toList();
            if (!memberIds.isEmpty()) {
                memberProfileRepository.findAllByAccount_IdIn(memberIds)
                        .forEach(p -> formMemberNameByAccountId.put(p.getAccountId(), p.getFullName()));
            }
        }

        List<UUID> organizationIds = items.stream()
                .filter(i -> i.getType() == QueueType.ORG_VERIFICATION)
                .map(i -> parseUuid(i.getRefId()))
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<UUID, OrganizationProfile> organizationsById = new HashMap<>();
        if (!organizationIds.isEmpty()) {
            organizationProfileRepository.findAllById(organizationIds)
                    .forEach(o -> organizationsById.put(o.getAccountId(), o));
        }

        List<UUID> withdrawalIds = items.stream()
                .filter(i -> i.getType() == QueueType.WITHDRAWAL)
                .map(i -> parseUuid(i.getRefId()))
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<UUID, ItemWithdrawalRequest> withdrawalsById = new HashMap<>();
        Map<UUID, MemberProfile> withdrawalMemberByAccountId = new HashMap<>();
        if (!withdrawalIds.isEmpty()) {
            itemWithdrawalRequestRepository.findAllWithProductByIdIn(withdrawalIds)
                    .forEach(w -> withdrawalsById.put(w.getId(), w));

            List<UUID> withdrawalMemberIds = withdrawalsById.values().stream()
                    .map(w -> w.getMember().getId())
                    .distinct()
                    .toList();
            if (!withdrawalMemberIds.isEmpty()) {
                memberProfileRepository.findAllByAccount_IdIn(withdrawalMemberIds)
                        .forEach(p -> withdrawalMemberByAccountId.put(p.getAccountId(), p));
            }
        }

        Map<String, String> withdrawalImageByProductId = new HashMap<>();
        if (!withdrawalsById.isEmpty()) {
            List<String> withdrawalProductIds = withdrawalsById.values().stream()
                    .map(w -> w.getProduct().getId())
                    .distinct()
                    .toList();
            for (ProductPhoto photo : productPhotoRepository
                    .findByProduct_IdInOrderByDisplayOrderAscIdAsc(withdrawalProductIds)) {
                withdrawalImageByProductId.putIfAbsent(photo.getProduct().getId(), photo.getImageUrl());
            }
        }

        List<UUID> donationIds = items.stream()
                .filter(i -> i.getType() == QueueType.DONATION_PREP || i.getType() == QueueType.DONATION_PICKUP
                        || i.getType() == QueueType.DONATION_REASSIGN)
                .map(i -> parseUuid(i.getRefId()))
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<UUID, Donation> donationsById = new HashMap<>();
        if (!donationIds.isEmpty()) {
            donationRepository.findAllWithDetailsByIdIn(donationIds)
                    .forEach(d -> donationsById.put(d.getId(), d));
        }

        List<UUID> violationReportIds = items.stream()
                .filter(i -> i.getType() == QueueType.VIOLATION_REPORT)
                .map(i -> parseUuid(i.getRefId())).filter(Objects::nonNull).distinct().toList();
        Map<UUID, ViolationReport> violationReportsById = new HashMap<>();
        Map<UUID, String> violationTargetNames = new HashMap<>();
        if (!violationReportIds.isEmpty()) {
            violationReportRepository.findAllById(violationReportIds)
                    .forEach(r -> violationReportsById.put(r.getId(), r));
            List<UUID> postIds = violationReportsById.values().stream()
                    .filter(r -> r.getTargetType() == ViolationTargetType.POST)
                    .map(ViolationReport::getTargetId).distinct().toList();
            if (!postIds.isEmpty()) {
                communityPostRepository.findAllById(postIds).forEach(p ->
                        violationTargetNames.put(p.getId(), excerpt(p.getContent())));
            }
            List<UUID> campaignIds = violationReportsById.values().stream()
                    .filter(r -> r.getTargetType() == ViolationTargetType.CAMPAIGN)
                    .map(ViolationReport::getTargetId).distinct().toList();
            if (!campaignIds.isEmpty()) {
                campaignRepository.findAllById(campaignIds).forEach(c ->
                        violationTargetNames.put(c.getId(), c.getTitle()));
            }
            List<UUID> organizationIdsForReports = violationReportsById.values().stream()
                    .filter(r -> r.getTargetType() == ViolationTargetType.ORGANIZATION_ACCOUNT)
                    .map(ViolationReport::getTargetId).distinct().toList();
            if (!organizationIdsForReports.isEmpty()) {
                organizationProfileRepository.findAllById(organizationIdsForReports).forEach(o ->
                        violationTargetNames.put(o.getAccountId(), o.getDisplayName()));
            }
        }

        List<UUID> reconsignDecisionIds = items.stream()
                .filter(i -> i.getType() == QueueType.RECONSIGN_COUNTER)
                .map(i -> parseUuid(i.getRefId())).filter(Objects::nonNull).distinct().toList();
        Map<UUID, EndOfTermDecision> reconsignDecisionsById = new HashMap<>();
        if (!reconsignDecisionIds.isEmpty()) {
            endOfTermDecisionRepository.findAllById(reconsignDecisionIds)
                    .forEach(d -> reconsignDecisionsById.put(d.getId(), d));
        }

        Instant now = Instant.now();
        List<QueueItemResponse> responses = items.stream().map(q -> {
            if (q.getType() == QueueType.PACKING) {
                UUID orderId = parseUuid(q.getRefId());
                Order order = orderId == null ? null : ordersById.get(orderId);
                if (order == null) {
                    return QueueItemResponse.from(q);
                }
                List<OrderItem> orderItems = orderItemsByOrderId.getOrDefault(orderId, List.of());
                long waitingMinutes = Duration.between(order.getCreatedAt(), now).toMinutes();
                return QueueItemResponse.fromPacking(q, order, orderItems.size(), waitingMinutes);
            }
            if (q.getType() == QueueType.LEGAL_CHANGE) {
                UUID requestId = parseUuid(q.getRefId());
                OrganizationLegalChangeRequest request = requestId == null ? null : legalChangesById.get(requestId);
                if (request == null) {
                    return QueueItemResponse.from(q);
                }
                OrganizationLegalChangeMapper.LegalChangeSummary summary = organizationLegalChangeMapper
                        .summarize(request.getProposedChanges(), request.getOrganization());
                return QueueItemResponse.fromLegalChange(q, request,
                        summary.fieldChanged(), summary.oldValue(), summary.newValue());
            }
            if (q.getType() == QueueType.RETURN) {
                UUID returnRequestId = parseUuid(q.getRefId());
                ReturnRequest returnRequest = returnRequestId == null ? null : returnRequestsById.get(returnRequestId);
                Order order = returnRequest == null ? null : returnOrdersById.get(returnRequest.getOrder().getId());
                if (order == null) {
                    return QueueItemResponse.from(q);
                }
                String sellerName = sellerNameByOrderId.get(order.getId());
                String buyerName = buyerNameByOrderId.get(order.getId());
                return QueueItemResponse.fromReturn(q, order, sellerName, buyerName);
            }
            if (q.getType() == QueueType.RETURN_SHIP_BACK) {
                UUID returnRequestId = parseUuid(q.getRefId());
                ReturnRequest returnRequest = returnRequestId == null ? null : returnRequestsById.get(returnRequestId);
                Order order = returnRequest == null ? null : returnOrdersById.get(returnRequest.getOrder().getId());
                if (returnRequest == null || order == null) {
                    return QueueItemResponse.from(q);
                }
                String buyerName = buyerNameByOrderId.get(order.getId());
                return QueueItemResponse.fromReturnShipBack(q, returnRequest, order, buyerName);
            }
            if (q.getType() == QueueType.FORM_REVIEW || q.getType() == QueueType.INSPECTION) {
                UUID formId = parseUuid(q.getRefId());
                ConsignmentForm form = formId == null ? null : formsById.get(formId);
                if (form == null) {
                    return QueueItemResponse.from(q);
                }
                String memberName = formMemberNameByAccountId.get(form.getMember().getId());
                return QueueItemResponse.fromConsignmentForm(q, form, memberName);
            }
            if (q.getType() == QueueType.ORG_VERIFICATION) {
                UUID organizationId = parseUuid(q.getRefId());
                OrganizationProfile organization = organizationId == null ? null : organizationsById.get(organizationId);
                if (organization == null) {
                    return QueueItemResponse.from(q);
                }
                return QueueItemResponse.fromOrganization(q, organization);
            }
            if (q.getType() == QueueType.WITHDRAWAL) {
                UUID withdrawalId = parseUuid(q.getRefId());
                ItemWithdrawalRequest withdrawal = withdrawalId == null ? null : withdrawalsById.get(withdrawalId);
                if (withdrawal == null) {
                    return QueueItemResponse.from(q);
                }
                MemberProfile memberProfile = withdrawalMemberByAccountId.get(withdrawal.getMember().getId());
                String memberName = memberProfile == null ? null : memberProfile.getFullName();
                String memberCode = memberProfile == null ? null : memberProfile.getMemberCode();
                String productImageUrl = withdrawalImageByProductId.get(withdrawal.getProduct().getId());
                return QueueItemResponse.fromWithdrawal(q, withdrawal, memberName, memberCode, productImageUrl);
            }
            if (q.getType() == QueueType.DONATION_PREP || q.getType() == QueueType.DONATION_PICKUP
                    || q.getType() == QueueType.DONATION_REASSIGN) {
                UUID donationId = parseUuid(q.getRefId());
                Donation donation = donationId == null ? null : donationsById.get(donationId);
                if (donation == null) {
                    return QueueItemResponse.from(q);
                }
                return QueueItemResponse.fromDonationPickup(q, donation);
            }
            return QueueItemResponse.from(q);
        }).toList();

        for (int i = 0; i < items.size(); i++) {
            QueueItem queueItem = items.get(i);
            QueueItemResponse response = responses.get(i);
            String itemName = response.getItemName();
            if (queueItem.getType() == QueueType.PACKING || queueItem.getType() == QueueType.RETURN
                    || queueItem.getType() == QueueType.RETURN_SHIP_BACK) {
                UUID orderId = parseUuid(queueItem.getRefId());
                itemName = orderId == null ? null : itemNamesByOrderId.get(orderId);
            } else if (queueItem.getType() == QueueType.VIOLATION_REPORT) {
                UUID reportId = parseUuid(queueItem.getRefId());
                ViolationReport report = reportId == null ? null : violationReportsById.get(reportId);
                itemName = report == null ? null : violationTargetNames.get(report.getTargetId());
            } else if (queueItem.getType() == QueueType.RECONSIGN_COUNTER) {
                UUID decisionId = parseUuid(queueItem.getRefId());
                EndOfTermDecision decision = decisionId == null ? null : reconsignDecisionsById.get(decisionId);
                itemName = decision == null || decision.getProduct() == null
                        ? null : decision.getProduct().getName();
            }
            if (itemName == null || itemName.isBlank()) itemName = response.getTargetName();
            if ((itemName == null || itemName.isBlank()) && response.getCampaignTitle() != null) {
                itemName = response.getCampaignTitle();
            }
            if ((itemName == null || itemName.isBlank()) && response.getOrganizationName() != null) {
                itemName = response.getOrganizationName();
            }
            if (itemName == null || itemName.isBlank()) itemName = queueItem.getType().name();
            response.setItemName(itemName);

            String refCode = response.getOrderNo() != null && !response.getOrderNo().isBlank()
                    ? response.getOrderNo() : response.getRefCode();
            if (refCode == null || refCode.isBlank()) refCode = queueItem.getRefId();
            response.setRefCode(refCode);
        }
        return responses;
    }

    private String productNames(List<OrderItem> items) {
        return items.stream().map(i -> i.getProduct() == null ? null : i.getProduct().getName())
                .filter(Objects::nonNull).map(String::trim).filter(n -> !n.isEmpty())
                .distinct().collect(java.util.stream.Collectors.joining(", "));
    }

    private String excerpt(String content) {
        if (content == null || content.isBlank()) return null;
        String normalized = content.trim().replaceAll("\\s+", " ");
        return normalized.length() <= 100 ? normalized : normalized.substring(0, 97) + "...";
    }

    private UUID parseUuid(String refId) {
        try {
            return UUID.fromString(refId);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    @Transactional
    public QueueClaimResponse claim(String id, Account moderator) {
        Warehouse warehouse = requireWarehouse(moderator);

        QueueItem item = queueItemRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.QUEUE_ITEM_NOT_FOUND));

        if (item.getWarehouse() != null && !item.getWarehouse().getId().equals(warehouse.getId())) {
            throw new AppException(ErrorCode.QUEUE_ITEM_NOT_FOUND);
        }

        Instant now = Instant.now();
        int updated = queueItemRepository.claimIfFree(id, moderator, now);
        if (updated == 0) {
            throw new AppException(ErrorCode.QUEUE_ITEM_ALREADY_CLAIMED);
        }
        logPackingTask(moderator, warehouse, item, "CLAIM_TASK");
        return QueueClaimResponse.builder()
                .id(id)
                .claimedBy(moderator.getId().toString())
                .claimedAt(now)
                .build();
    }

    @Override
    @Transactional
    public void release(String id, Account moderator) {
        QueueItem item = queueItemRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.QUEUE_ITEM_NOT_FOUND));

        if (item.getClaimedBy() == null || !item.getClaimedBy().getId().equals(moderator.getId())) {
            throw new AppException(ErrorCode.QUEUE_ITEM_NOT_CLAIMED_BY_YOU);
        }
        item.setClaimedBy(null);
        item.setClaimedAt(null);
        queueItemRepository.save(item);
        Warehouse warehouse = item.getWarehouse() != null ? item.getWarehouse() : moderator.getWarehouse();
        logPackingTask(moderator, warehouse, item, "RELEASE_TASK");
    }

    @Override
    @Transactional
    public void requireNotClaimedByOther(QueueType type, String refId, Account moderator) {
        queueItemRepository.findByTypeAndRefIdForUpdate(type, refId).ifPresent(item -> {
            Account claimedBy = item.getClaimedBy();
            if (claimedBy != null && (moderator == null || !claimedBy.getId().equals(moderator.getId()))) {
                throw new AppException(ErrorCode.QUEUE_ITEM_ALREADY_CLAIMED);
            }
        });
    }

    @Override
    @Transactional
    public boolean claimForModeratorIfFree(QueueType type, String refId, Account moderator) {
        QueueItem item = queueItemRepository.findByTypeAndRefIdForUpdate(type, refId).orElse(null);
        if (item == null || item.getClaimedBy() != null) {
            return false;
        }
        item.setClaimedBy(moderator);
        item.setClaimedAt(Instant.now());
        queueItemRepository.save(item);
        return true;
    }

    private void logPackingTask(Account moderator, Warehouse warehouse, QueueItem item, String action) {
        if (item.getType() != QueueType.PACKING || warehouse == null) {
            return;
        }
        UUID orderId = parseUuid(item.getRefId());
        String orderNo = orderId == null ? null : orderRepository.findById(orderId).map(Order::getOrderNo).orElse(null);
        ObjectNode detail = objectMapper.createObjectNode();
        detail.put("label", orderNo != null ? orderNo : item.getRefId());
        detail.put("queueItemId", item.getId());
        auditLogger.logWarehouse(moderator, warehouse, WarehouseAuditGroup.PACKING, action,
                "ORDER", item.getRefId(), "SUCCESS", detail);
    }

    @Override
    @Transactional
    public QueueItem enqueue(QueueType type, String refId, Warehouse warehouse) {
        return queueItemRepository.findByTypeAndRefId(type, refId)
                .orElseGet(() -> {
                    QueueItem created = queueItemRepository.save(
                            QueueItem.builder().type(type).refId(refId).warehouse(warehouse).build());
                    notifyModerators(type, created, warehouse);
                    return created;
                });
    }

    private void notifyModerators(QueueType type, QueueItem queueItem, Warehouse warehouse) {
        String refId = queueItem.getRefId();
        UUID targetId = parseUuid(refId);
        if (targetId == null) return;
        NotificationTargetType target = switch (type) {
            case FORM_REVIEW, INSPECTION -> NotificationTargetType.CONSIGNMENT_FORM;
            case PACKING -> NotificationTargetType.ORDER;
            case RETURN, RETURN_SHIP_BACK -> NotificationTargetType.RETURN_REQUEST;
            case WITHDRAWAL -> NotificationTargetType.WITHDRAWAL;
            case ORG_VERIFICATION -> NotificationTargetType.ORGANIZATION;
            case LEGAL_CHANGE -> NotificationTargetType.LEGAL_CHANGE;
            case VIOLATION_REPORT -> NotificationTargetType.VIOLATION_REPORT;
            case DONATION_PICKUP, DONATION_REASSIGN, DONATION_PREP -> NotificationTargetType.DONATION;
            case RECONSIGN_COUNTER -> NotificationTargetType.CONSIGNMENT_RECEIPT;
        };
        String task = switch (type) {
            case FORM_REVIEW -> "Duyệt yêu cầu ký gửi";
            case INSPECTION -> "Kiểm định món ký gửi";
            case PACKING -> "Đóng gói đơn hàng";
            case RETURN -> "Xử lý yêu cầu trả hàng";
            case RETURN_SHIP_BACK -> "Tạo vận đơn gửi lại hàng trả";
            case WITHDRAWAL -> "Xử lý yêu cầu rút hàng";
            case ORG_VERIFICATION -> "Xác minh tổ chức";
            case LEGAL_CHANGE -> "Duyệt thay đổi thông tin pháp lý";
            case VIOLATION_REPORT -> "Xử lý báo cáo";
            case DONATION_PICKUP -> "Bàn giao lượt quyên góp";
            case DONATION_REASSIGN -> "Chuyển lượt quyên góp tạm giữ";
            case DONATION_PREP -> "Chuẩn bị món quyên góp";
            case RECONSIGN_COUNTER -> "Phản hồi đề xuất giá ký gửi lại";
        };
        List<Account> moderators = warehouse == null
                ? accountRepository.findByRole(Role.MODERATOR)
                : accountRepository.findByRoleAndWarehouse_Id(Role.MODERATOR, warehouse.getId());
        if (moderators.isEmpty()) return;
        QueueItemResponse details = toResponses(List.of(queueItem)).get(0);
        String message = java.util.stream.Stream.of(task, details.getRefCode(), details.getItemName())
                .filter(value -> value != null && !value.isBlank())
                .collect(java.util.stream.Collectors.joining(" · "));
        for (Account moderator : moderators) {
            businessNotifications.send(moderator, NotificationType.QUEUE_TASK, "Có việc mới cần xử lý",
                    message, target, targetId, warehouse == null ? null : warehouse.getId());
        }
    }

    @Override
    @Transactional
    public void dequeue(QueueType type, String refId) {
        queueItemRepository.findByTypeAndRefId(type, refId).ifPresent(queueItemRepository::delete);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> findItemId(QueueType type, String refId) {
        return queueItemRepository.findByTypeAndRefId(type, refId).map(QueueItem::getId);
    }

    private Warehouse requireWarehouse(Account moderator) {
        if (moderator.getWarehouse() == null) {
            throw new AppException(ErrorCode.MODERATOR_NO_WAREHOUSE);
        }
        return moderator.getWarehouse();
    }

    private QueueType parseType(String type) {
        try {
            return QueueType.valueOf(type.trim());
        } catch (IllegalArgumentException e) {
            throw new AppException(ErrorCode.INVALID_QUEUE_TYPE);
        }
    }
}
