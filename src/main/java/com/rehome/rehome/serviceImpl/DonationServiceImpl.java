package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.dto.request.TransferDonationsRequest;

import java.util.ArrayList;
import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import com.rehome.rehome.util.CloudinaryImageUrls;
import com.rehome.rehome.entity.enums.AccountStatus;
import com.rehome.rehome.repository.AccountRepository;

import com.rehome.rehome.dto.request.CreateCampaignDonationNoteRequest;
import com.rehome.rehome.dto.request.CreateDonationNoteRequest;
import com.rehome.rehome.dto.request.CreateDonationRequest;
import com.rehome.rehome.dto.request.HandoverDonationsRequest;
import com.rehome.rehome.dto.response.CampaignDonationSummaryResponse;
import com.rehome.rehome.dto.response.DonationHandoverResponse;
import com.rehome.rehome.dto.response.DonationProductResponse;
import com.rehome.rehome.dto.response.DonationNoteResponse;
import com.rehome.rehome.dto.response.DonationResponse;
import com.rehome.rehome.dto.response.PageResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.auth.ModeratorProfile;
import com.rehome.rehome.entity.auth.OrganizationProfile;
import com.rehome.rehome.entity.enums.CampaignStatus;
import com.rehome.rehome.entity.enums.DonationSource;
import com.rehome.rehome.entity.enums.DonationStatus;
import com.rehome.rehome.entity.enums.NotificationTargetType;
import com.rehome.rehome.entity.enums.NotificationType;
import com.rehome.rehome.entity.enums.QueueType;
import com.rehome.rehome.entity.enums.UploadFolder;
import com.rehome.rehome.entity.enums.VerificationStatus;
import com.rehome.rehome.entity.marketplace.Campaign;
import com.rehome.rehome.entity.marketplace.Donation;
import com.rehome.rehome.entity.marketplace.DonationNote;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.ProductPhoto;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.BadRequestException;
import com.rehome.rehome.exception.ConflictException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.exception.ForbiddenException;
import com.rehome.rehome.repository.CampaignRepository;
import com.rehome.rehome.repository.DonationNoteRepository;
import com.rehome.rehome.repository.DonationRepository;
import com.rehome.rehome.repository.ModeratorProfileRepository;
import com.rehome.rehome.repository.OrganizationProfileRepository;
import com.rehome.rehome.repository.ProductPhotoRepository;
import com.rehome.rehome.repository.WarehouseRepository;
import com.rehome.rehome.service.DonationService;
import com.rehome.rehome.service.NotificationService;
import com.rehome.rehome.service.QueueService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DonationServiceImpl implements DonationService {

    private static final String WAREHOUSE_NOT_FOUND = "Không tìm thấy điểm ký gửi.";
    private static final String CAMPAIGN_NOT_FOUND = "Không tìm thấy chiến dịch.";
    private static final String ORGANIZATION_OR_WAREHOUSE_NOT_FOUND =
            "Không tìm thấy tổ chức hoặc điểm ký gửi.";
    private static final String INVALID_DONATION_LIST = "Danh sách quyên góp không hợp lệ.";
    private static final int MAX_PAGE_SIZE = 50;
    private static final int SUMMARY_PHOTO_LIMIT = 30;

    /**
     * Ảnh nhúng trong ghi chú lượt quầy dạng markdown {@code ![nhãn](https://...)} — web Moderator chưa có
     * cột ảnh riêng thì nhúng vào ghi chú. Cùng quy tắc với app (orgPortal/utils/donationNote.js).
     */
    private static final Pattern NOTE_IMAGE = Pattern.compile("!\\[[^\\]]*\\]\\((https?://[^\\s)]+)\\)");

    private final com.rehome.rehome.component.AuditLogger auditLogger;
    private final com.rehome.rehome.service.ContentModerationService moderation;
    private final AccountRepository accountRepository;
    private final DonationRepository donationRepository;
    private final DonationNoteRepository donationNoteRepository;
    private final WarehouseRepository warehouseRepository;
    private final OrganizationProfileRepository organizationProfileRepository;
    private final CampaignRepository campaignRepository;
    private final ModeratorProfileRepository moderatorProfileRepository;
    private final ProductPhotoRepository productPhotoRepository;
    private final NotificationService notificationService;
    private final QueueService queueService;

    @Value("${app.storage.public-base-url:http://localhost:8080/files}")
    private String localUploadBaseUrl = "http://localhost:8080/files";

    @Value("${cloudinary.cloud-name:}")
    private String cloudName = "";

    @Override
    @Transactional
    public DonationResponse recordDonation(Account moderator, UUID warehouseId, CreateDonationRequest request) {
        boolean anonymous = Boolean.TRUE.equals(request.getIsAnonymous());
        if (!anonymous && !StringUtils.hasText(request.getDonorName())) {
            throw new BadRequestException("Vui lòng nhập tên người quyên góp hoặc chọn ẩn danh.");
        }

        Warehouse warehouse = requireOwnWarehouse(moderator, warehouseId, WAREHOUSE_NOT_FOUND);
        Campaign campaign = requireCampaignServingWarehouse(warehouse, request.getCampaignId());

        Donation donation = Donation.pendingAt(warehouse, campaign, request.getDonorName(), anonymous,
                        request.getNote())
                .photoUrls(validatePhotoUrls(request.getPhotoUrls()))
                .recordedBy(moderator)
                .createdAt(Instant.now())
                .build();
        donationRepository.save(donation);

        notificationService.notify(
                campaign.getOrganization().getAccount(),
                NotificationType.DONATION_RECORDED,
                "Có lượt quyên góp mới",
                "Điểm ký gửi \"" + warehouse.getName()
                        + "\" vừa ghi nhận 1 lượt quyên góp cho chiến dịch của bạn, đang chờ bạn đến lấy.",
                NotificationTargetType.CAMPAIGN,
                campaign.getId(),
                warehouse.getId());

        auditLogger.logOperation(moderator, "RECORD_DONATION", "DONATION", donation.getId(), "PENDING_PICKUP");
        return toResponse(donation, resolveModeratorCode(moderator.getId()), Map.of());
    }

    @Override
    @Transactional(readOnly = true)
    public List<DonationResponse> listDonations(Account moderator, UUID warehouseId, UUID campaignId,
                                                 DonationStatus status) {
        requireOwnWarehouse(moderator, warehouseId, WAREHOUSE_NOT_FOUND);

        List<Donation> donations;
        if (campaignId != null && status != null) {
            donations = donationRepository.findByWarehouse_IdAndCampaign_IdAndStatusOrderByCreatedAtDesc(
                    warehouseId, campaignId, status);
        } else if (campaignId != null) {
            donations = donationRepository.findByWarehouse_IdAndCampaign_IdOrderByCreatedAtDesc(
                    warehouseId, campaignId);
        } else if (status != null) {
            donations = donationRepository.findByWarehouse_IdAndStatusOrderByCreatedAtDesc(warehouseId, status);
        } else {
            donations = donationRepository.findByWarehouse_IdOrderByCreatedAtDesc(warehouseId);
        }

        if (status == DonationStatus.ON_HOLD) {
            donations = donations.stream().sorted(java.util.Comparator.comparing(
                    Donation::getHeldAt, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                    .toList();
        }
        Map<UUID, ModeratorProfile> moderatorProfiles = loadModeratorProfiles(donations);
        Map<String, String> photoByProductId = loadFirstPhotoUrls(donations);
        return donations.stream().map(d -> toResponse(d, moderatorProfiles, photoByProductId)).toList();
    }

    private Campaign requireCampaignServingWarehouse(Warehouse warehouse, String rawCampaignId) {
        if (!StringUtils.hasText(rawCampaignId)) {
            throw new BadRequestException("Vui lòng chọn chiến dịch.");
        }
        UUID campaignId;
        try {
            campaignId = UUID.fromString(rawCampaignId.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(CAMPAIGN_NOT_FOUND);
        }
        Campaign campaign = campaignRepository.findByIdForUpdate(campaignId)
                .orElseThrow(() -> new IllegalArgumentException(CAMPAIGN_NOT_FOUND));
        boolean servesThisWarehouse = campaign.getWarehouses().stream()
                .anyMatch(w -> w.getId().equals(warehouse.getId()));
        if (!servesThisWarehouse) {
            throw new IllegalArgumentException(CAMPAIGN_NOT_FOUND);
        }
        requireNotHidden(campaign);
        return campaign;
    }

    private void requireNotHidden(Campaign campaign) {
        if (campaign.getStatus() == CampaignStatus.HIDDEN) {
            throw new ConflictException(
                    "Chiến dịch đang bị ẩn do vi phạm, không thể ghi nhận quyên góp mới.",
                    "CAMPAIGN_HIDDEN");
        }
    }

    private String resolveModeratorCode(UUID moderatorAccountId) {
        return moderatorProfileRepository.findById(moderatorAccountId)
                .map(ModeratorProfile::getModeratorCode)
                .orElse(null);
    }

    private Map<UUID, ModeratorProfile> loadModeratorProfiles(List<Donation> donations) {
        Set<UUID> ids = donations.stream()
                .map(Donation::getRecordedBy)
                .filter(Objects::nonNull)
                .map(Account::getId)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return moderatorProfileRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(ModeratorProfile::getAccountId, Function.identity(), (a, b) -> a));
    }

    @Override
    @Transactional
    public DonationHandoverResponse handoverDonations(Account moderator, UUID warehouseId,
                                                      HandoverDonationsRequest request) {
        List<UUID> donationIds = parseDonationIds(request.getDonationIds());

        Warehouse warehouse = requireOwnWarehouse(moderator, warehouseId, ORGANIZATION_OR_WAREHOUSE_NOT_FOUND);
        OrganizationProfile organization = requireVerifiedOrganization(request.getOrganizationId());
        Campaign campaign = requireOwnCampaign(organization.getAccountId(), request.getCampaignId());

        List<Donation> donations = donationRepository.findByIdInAndWarehouse_Id(donationIds, warehouseId);
        if (donations.size() != donationIds.size()
                || donations.stream().anyMatch(d -> d.getStatus() != DonationStatus.PENDING_PICKUP)
                || donations.stream().anyMatch(d -> d.getCampaign() == null
                        || !d.getCampaign().getId().equals(campaign.getId()))) {
            throw new BadRequestException(INVALID_DONATION_LIST);
        }

        Instant handedOverAt = Instant.now();
        donations.forEach(donation -> {
            donation.setStatus(DonationStatus.HANDED_OVER);
            donation.setHandedOverToOrganization(organization);
            donation.setHandedOverAt(handedOverAt);
        });
        donationRepository.saveAll(donations);

        for (Donation donation : donations) {
            auditLogger.logOperation(moderator, "HANDOVER_DONATION", "DONATION", donation.getId(), "HANDED_OVER");
            if (donation.getSource() == DonationSource.CONSIGNED_ITEM && donation.getProduct() != null) {
                String refId = donation.getId().toString();
                queueService.dequeue(QueueType.DONATION_PREP, refId);
                queueService.dequeue(QueueType.DONATION_PICKUP, refId);
                Product product = donation.getProduct();
                notificationService.notifyProduct(product.getMember(), NotificationType.DONATION_HANDED_OVER,
                        "Đã bàn giao món quyên góp",
                        "Món " + product.getName() + " đã được bàn giao cho " + organization.getDisplayName(),
                        product.getId(), warehouseId);
            }
        }
        notificationService.notify(organization.getAccount(), NotificationType.DONATION_HANDED_OVER,
                "Đã bàn giao lượt quyên góp",
                "Đã nhận " + donations.size() + " lượt quyên góp tại " + warehouse.getName(),
                NotificationTargetType.CAMPAIGN, campaign.getId(), warehouseId);

        return DonationHandoverResponse.builder()
                .handedOverCount(donations.size())
                .organizationId(organization.getAccountId().toString())
                .status(DonationStatus.HANDED_OVER.name())
                .build();
    }

    private List<String> validatePhotoUrls(List<String> urls) {
        if (urls == null) {
            return new ArrayList<>();
        }
        if (urls.size() > 5) {
            throw new BadRequestException("Tối đa 5 ảnh quyên góp.");
        }
        for (String url : urls) {
            if (!isUploadUrl(url)) {
                throw new BadRequestException("URL ảnh quyên góp không hợp lệ.");
            }
        }
        return new ArrayList<>(urls);
    }

    /** Như validatePhotoUrls, thêm điều kiện ảnh phải nằm trong thư mục upload DONATION. */
    private List<String> validateDonationNotePhotoUrls(List<String> urls) {
        List<String> validated = validatePhotoUrls(urls);
        for (String url : validated) {
            if (!isInUploadFolder(url, UploadFolder.DONATION)) {
                throw new BadRequestException("URL ảnh quyên góp không hợp lệ.");
            }
        }
        return validated;
    }

    /** Chỉ gọi sau isUploadUrl(url) == true: URL đã chắc chắn là local hoặc Cloudinary của mình. */
    private boolean isInUploadFolder(String url, UploadFolder folder) {
        String folderPrefix = folder.getPath() + "/";
        String localPrefix = localUploadBaseUrl.endsWith("/") ? localUploadBaseUrl : localUploadBaseUrl + "/";
        if (url.startsWith(localPrefix)) {
            return url.substring(localPrefix.length()).startsWith(folderPrefix);
        }
        // Cloudinary secure_url: /<cloud>/image/upload/v<version>/<folder>/<uuid>.<ext>
        String afterUpload = URI.create(url).getPath().substring(("/" + cloudName + "/image/upload/").length());
        return afterUpload.replaceFirst("^v\\d+/", "").startsWith(folderPrefix);
    }

    private boolean isUploadUrl(String url) {
        if (url == null || url.isBlank() || url.length() > 2048) {
            return false;
        }
        try {
            URI uri = URI.create(url);
            if (!uri.equals(uri.normalize()) || uri.getUserInfo() != null || uri.getFragment() != null) {
                return false;
            }
            String localPrefix = localUploadBaseUrl.endsWith("/") ? localUploadBaseUrl : localUploadBaseUrl + "/";
            if (url.startsWith(localPrefix)) {
                return true;
            }
            return !cloudName.isBlank() && CloudinaryImageUrls.isOwnCloudinaryUrl(url)
                    && uri.getPath().startsWith("/" + cloudName + "/image/upload/");
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    @Override
    @Transactional
    public void holdPendingDonations(UUID organizationId) {
        holdDonations(donationRepository.findPendingForOrganization(organizationId), "Tổ chức đã bị khoá");
    }

    @Override
    @Transactional
    public void holdCampaignDonations(UUID campaignId) {
        holdDonations(donationRepository.findForCampaignByStatus(campaignId, DonationStatus.PENDING_PICKUP),
                "Chiến dịch đã được tạm ẩn");
    }

    private void holdDonations(List<Donation> donations, String reason) {
        Instant now = Instant.now();
        for (Donation donation : donations) {
            donation.setStatus(DonationStatus.ON_HOLD);
            donation.setHeldAt(now);
            donation.setHoldReason(reason);
            String refId = donation.getId().toString();
            if (donation.getSource() == DonationSource.CONSIGNED_ITEM) {
                queueService.dequeue(QueueType.DONATION_PREP, refId);
                queueService.dequeue(QueueType.DONATION_PICKUP, refId);
                notifyConsignedDonor(donation, NotificationType.DONATION_ON_HOLD,
                        "Lượt quyên góp đang tạm giữ", "Món đồ của bạn đang được giữ tại điểm nhận.");
            }
            queueService.enqueue(QueueType.DONATION_REASSIGN, refId, donation.getWarehouse());
        }
    }

    @Override
    @Transactional
    public void restoreCampaignDonations(UUID campaignId) {
        donationRepository.findForCampaignByStatus(campaignId, DonationStatus.ON_HOLD)
                .forEach(this::returnToPickup);
    }

    private void returnToPickup(Donation donation) {
        donation.setStatus(DonationStatus.PENDING_PICKUP);
        String refId = donation.getId().toString();
        queueService.dequeue(QueueType.DONATION_REASSIGN, refId);
        if (donation.getSource() == DonationSource.CONSIGNED_ITEM) {
            queueService.enqueue(QueueType.DONATION_PREP, refId, donation.getWarehouse());
        }
    }

    private void notifyConsignedDonor(Donation donation, NotificationType type, String title, String message) {
        Product product = donation.getProduct();
        if (donation.getSource() == DonationSource.CONSIGNED_ITEM && product != null) {
            notificationService.notifyProduct(product.getMember(), type, title, message,
                    product.getId(), donation.getWarehouse().getId());
        }
    }

    @Override
    @Transactional
    public List<DonationResponse> transferHeldDonations(Account moderator, UUID warehouseId,
                                                         TransferDonationsRequest request) {
        return reassign(moderator, warehouseId, request.donationIds(), request.campaignId(), request.organizationId());
    }

    @Override
    @Transactional
    public List<DonationResponse> reassignDonations(Account moderator, UUID warehouseId, List<String> donationIds,
                                                     UUID campaignId) {
        return reassign(moderator, warehouseId, donationIds, campaignId, null);
    }

    private List<DonationResponse> reassign(Account moderator, UUID warehouseId, List<String> rawIds,
                                            UUID campaignId, UUID expectedOrganizationId) {
        Warehouse warehouse;
        List<UUID> ids;
        try {
            warehouse = requireOwnWarehouse(moderator, warehouseId, ORGANIZATION_OR_WAREHOUSE_NOT_FOUND);
            ids = parseDonationIds(rawIds);
        } catch (IllegalArgumentException | AppException | BadRequestException ex) {
            throw new ConflictException("Lượt quyên góp hoặc điểm nhận không hợp lệ.", "DONATION_REASSIGN_INVALID");
        }
        if (campaignId == null) {
            throw invalidDestination();
        }
        UUID organizationId = expectedOrganizationId;
        if (organizationId == null) {
            organizationId = campaignRepository.findOrganizationId(campaignId).orElseThrow(this::invalidDestination);
        }
        Account recipient = accountRepository.findByIdForUpdate(organizationId)
                .filter(account -> account.getStatus() == AccountStatus.ACTIVE)
                .orElseThrow(this::invalidDestination);
        Campaign campaign = campaignRepository.findByIdForUpdate(campaignId).orElseThrow(this::invalidDestination);
        Instant now = Instant.now();
        if (!campaign.getOrganization().getAccountId().equals(organizationId)
                || campaign.getOrganization().getVerificationStatus() != VerificationStatus.VERIFIED
                || campaign.getStatus() != CampaignStatus.OPEN || !campaign.getEndTime().isAfter(now)
                || campaign.getWarehouses().stream().noneMatch(w -> w.getId().equals(warehouseId))) {
            throw invalidDestination();
        }
        List<Donation> donations = donationRepository.findByIdInAndWarehouse_Id(ids, warehouseId);
        if (donations.size() != ids.size() || donations.stream().anyMatch(d ->
                d.getStatus() != DonationStatus.ON_HOLD || d.getCampaign() == null
                        || campaignId.equals(d.getCampaign().getId()))) {
            throw new ConflictException("Chỉ được chuyển các lượt đang tạm giữ tại kho này.",
                    "DONATION_REASSIGN_INVALID");
        }
        for (Donation donation : donations) {
            Campaign original = donation.getCampaign();
            donation.setReassignedFromCampaign(original);
            donation.setReassignedAt(now);
            donation.setReassignedBy(moderator);
            donation.setCampaign(campaign);
            returnToPickup(donation);
            notifyConsignedDonor(donation, NotificationType.DONATION_REASSIGNED, "Lượt quyên góp đã được chuyển",
                    "Món đồ của bạn đã được chuyển sang một chiến dịch nhận quyên góp khác.");
            auditLogger.logOperation(moderator, "REASSIGN_DONATION", "DONATION", donation.getId(),
                    "campaign " + original.getId() + " -> " + campaignId);
        }
        notificationService.notify(recipient, NotificationType.DONATION_RECORDED,
                "Có lượt quyên góp được chuyển đến",
                "Kho " + warehouse.getName() + " đã chuyển " + donations.size() + " lượt quyên góp.",
                NotificationTargetType.CAMPAIGN, campaignId, warehouseId);
        Map<UUID, ModeratorProfile> moderators = loadModeratorProfiles(donations);
        Map<String, String> photos = loadFirstPhotoUrls(donations);
        return donations.stream().map(d -> toResponse(d, moderators, photos)).toList();
    }

    private ConflictException invalidDestination() {
        return new ConflictException("Chọn chiến dịch còn mở và nhận đồ tại kho này.",
                "DONATION_REASSIGN_CAMPAIGN_INVALID");
    }

    private List<UUID> parseDonationIds(List<String> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            throw new BadRequestException(INVALID_DONATION_LIST);
        }
        try {
            return rawIds.stream()
                    .map(id -> UUID.fromString(id.trim()))
                    .distinct()
                    .toList();
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BadRequestException(INVALID_DONATION_LIST);
        }
    }

    private OrganizationProfile requireVerifiedOrganization(String rawOrganizationId) {
        if (!StringUtils.hasText(rawOrganizationId)) {
            throw new IllegalArgumentException(ORGANIZATION_OR_WAREHOUSE_NOT_FOUND);
        }
        UUID organizationId;
        try {
            organizationId = UUID.fromString(rawOrganizationId.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(ORGANIZATION_OR_WAREHOUSE_NOT_FOUND);
        }
        return organizationProfileRepository.findById(organizationId)
                .filter(o -> o.getVerificationStatus() == VerificationStatus.VERIFIED)
                .orElseThrow(() -> new IllegalArgumentException(ORGANIZATION_OR_WAREHOUSE_NOT_FOUND));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<DonationResponse> listOrganizationDonations(UUID organizationAccountId, UUID campaignId,
                                                                     UUID warehouseId, DonationStatus status,
                                                                     int page, int size) {
        requireVerifiedOrganizationAccount(organizationAccountId);

        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<Donation> donations;
        if (status == null) {
            donations = donationRepository.findVisibleForOrganization(
                    organizationAccountId, DonationStatus.PENDING_PICKUP, campaignId, warehouseId, pageable);
        } else if (status == DonationStatus.PENDING_PICKUP) {
            donations = donationRepository.findByStatusWithFilters(
                    DonationStatus.PENDING_PICKUP, campaignId, warehouseId, pageable);
        } else {
            donations = donationRepository.findHandedOverForOrganization(
                    organizationAccountId, status, campaignId, warehouseId, pageable);
        }

        Map<UUID, ModeratorProfile> moderatorProfiles = loadModeratorProfiles(donations.getContent());
        Map<String, String> photoByProductId = loadFirstPhotoUrls(donations.getContent());
        return PageResponse.from(donations.map(d -> toResponse(d, moderatorProfiles, photoByProductId)));
    }

    @Override
    @Transactional
    public DonationNoteResponse createDonationNote(UUID organizationAccountId,
                                                   CreateDonationNoteRequest request) {
        boolean anonymous = requireDonorNameOrAnonymous(request.getIsAnonymous(), request.getDonorName());

        OrganizationProfile organization = organizationProfileRepository.findById(organizationAccountId)
                .orElseThrow(() -> new AppException(ErrorCode.ORGANIZATION_PROFILE_NOT_FOUND));
        Campaign campaign = resolveOwnCampaign(organizationAccountId, request.getCampaignId());
        if (campaign != null) {
            requireNotHidden(campaign);
        }

        return saveDonationNote(organization, campaign, request.getDonorName(), anonymous, request.getNote(),
                new ArrayList<>());
    }

    @Override
    @Transactional
    public DonationNoteResponse createCampaignDonationNote(UUID organizationAccountId, UUID campaignId,
                                                            CreateCampaignDonationNoteRequest request) {
        boolean anonymous = requireDonorNameOrAnonymous(request.getIsAnonymous(), request.getDonorName());
        List<String> photoUrls = validateDonationNotePhotoUrls(request.getPhotoUrls());

        OrganizationProfile organization = organizationProfileRepository.findById(organizationAccountId)
                .orElseThrow(() -> new AppException(ErrorCode.ORGANIZATION_PROFILE_NOT_FOUND));
        Campaign campaign = campaignRepository.findById(campaignId)
                .filter(c -> c.getOrganization().getAccountId().equals(organizationAccountId))
                .orElseThrow(() -> new IllegalArgumentException(CAMPAIGN_NOT_FOUND));
        requireNotHidden(campaign);

        return saveDonationNote(organization, campaign, request.getDonorName(), anonymous, request.getNote(),
                photoUrls);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<DonationNoteResponse> listCampaignDonationNotes(UUID organizationAccountId, UUID campaignId,
                                                                          int page, int size) {
        requireOwnCampaign(organizationAccountId, campaignId);

        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE));
        Page<DonationNote> notes = donationNoteRepository.findByCampaign_IdOrderByCreatedAtDesc(campaignId, pageable);
        return PageResponse.from(notes.map(DonationServiceImpl::toNoteResponse));
    }

    @Override
    @Transactional
    public DonationNoteResponse updateCampaignDonationNote(UUID organizationAccountId, UUID campaignId, UUID noteId,
                                                            CreateCampaignDonationNoteRequest request) {
        boolean anonymous = requireDonorNameOrAnonymous(request.getIsAnonymous(), request.getDonorName());
        // Danh sách ảnh cuối cùng: ảnh cũ muốn giữ thì app gửi lại, không gửi (null) = bỏ hết ảnh.
        List<String> photoUrls = validateDonationNotePhotoUrls(request.getPhotoUrls());

        DonationNote donationNote = requireEditableNote(organizationAccountId, campaignId, noteId);
        moderation.check(organizationAccountId, "DONATION_NOTE", request.getNote());

        donationNote.setDonorName(anonymous ? null : request.getDonorName());
        donationNote.setIsAnonymous(anonymous);
        donationNote.setNote(request.getNote());
        donationNote.getPhotoUrls().clear();
        donationNote.getPhotoUrls().addAll(photoUrls);
        donationNote.setUpdatedAt(Instant.now());
        donationNoteRepository.save(donationNote);

        return toNoteResponse(donationNote);
    }

    @Override
    @Transactional
    public void deleteCampaignDonationNote(UUID organizationAccountId, UUID campaignId, UUID noteId) {
        // Xoá hẳn (ảnh trong donation_note_photos đi theo): biến khỏi danh sách và khỏi donationNoteCount.
        donationNoteRepository.delete(requireEditableNote(organizationAccountId, campaignId, noteId));
    }

    /** 404 chiến dịch, 403 không phải tổ chức sở hữu, 404 ghi chép không thuộc chiến dịch, 409 chiến dịch không OPEN. */
    private DonationNote requireEditableNote(UUID organizationAccountId, UUID campaignId, UUID noteId) {
        Campaign campaign = requireOwnCampaign(organizationAccountId, campaignId);
        DonationNote donationNote = donationNoteRepository.findByIdAndCampaign_Id(noteId, campaignId)
                .orElseThrow(() -> new AppException(ErrorCode.DONATION_NOTE_NOT_FOUND));
        // Đã đóng / bị ẩn thì khoá: số liệu bài tổng kết đã đăng không được lệch về sau.
        if (campaign.getStatus() != CampaignStatus.OPEN) {
            throw new AppException(ErrorCode.DONATION_NOTE_LOCKED);
        }
        return donationNote;
    }

    private Campaign requireOwnCampaign(UUID organizationAccountId, UUID campaignId) {
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new IllegalArgumentException(CAMPAIGN_NOT_FOUND));
        if (!campaign.getOrganization().getAccountId().equals(organizationAccountId)) {
            throw new ForbiddenException("Chiến dịch không thuộc tổ chức của bạn.");
        }
        return campaign;
    }

    @Override
    @Transactional(readOnly = true)
    public CampaignDonationSummaryResponse getCampaignSummary(UUID organizationAccountId, UUID campaignId) {
        // Chiến dịch bị ẩn vẫn trả số liệu; app tự ẩn nút đăng bài.
        requireOwnCampaign(organizationAccountId, campaignId);

        Map<DonationSource, Map<DonationStatus, Long>> counts = new EnumMap<>(DonationSource.class);
        for (Object[] row : donationRepository.countByCampaignGroupedBySourceAndStatus(campaignId)) {
            counts.computeIfAbsent((DonationSource) row[0], k -> new EnumMap<>(DonationStatus.class))
                    .put((DonationStatus) row[1], (Long) row[2]);
        }
        CampaignDonationSummaryResponse.VerifiedCount direct = verifiedCount(counts.get(DonationSource.DIRECT));
        CampaignDonationSummaryResponse.VerifiedCount consigned = verifiedCount(counts.get(DonationSource.CONSIGNED_ITEM));
        long ownAddress = donationNoteRepository.countByCampaign_Id(campaignId);
        long verified = direct.getTotal() + consigned.getTotal();

        return CampaignDonationSummaryResponse.builder()
                .direct(direct)
                .consigned(consigned)
                .ownAddress(new CampaignDonationSummaryResponse.NoteCount(ownAddress))
                .verifiedCount(verified)
                .totalDonations(verified + ownAddress)
                .photos(summaryPhotos(campaignId))
                .build();
    }

    /** Lượt ON_HOLD (tạm giữ, có thể bị chuyển sang chiến dịch khác) không tính. */
    private static CampaignDonationSummaryResponse.VerifiedCount verifiedCount(Map<DonationStatus, Long> byStatus) {
        Map<DonationStatus, Long> safe = byStatus == null ? Map.of() : byStatus;
        long handedOver = safe.getOrDefault(DonationStatus.HANDED_OVER, 0L);
        long pendingPickup = safe.getOrDefault(DonationStatus.PENDING_PICKUP, 0L);
        return new CampaignDonationSummaryResponse.VerifiedCount(handedOver + pendingPickup, handedOver, pendingPickup);
    }

    /** Một lượt / một ghi chép có ảnh, để trộn hai nguồn theo thời gian. */
    private record SummaryPhotoSource(Instant createdAt, Donation donation, DonationNote note) {
    }

    /**
     * Tối đa 30 ảnh, mới nhất trước, bỏ trùng: lượt ký gửi → ảnh đầu của món (CONSIGNED); lượt quầy →
     * photoUrls rồi ảnh nhúng trong ghi chú (DIRECT); ghi chép tại địa chỉ riêng → photoUrls (NOTE).
     * Duyệt từ mới tới cũ và dừng khi đủ 30, nên chỉ nạp ảnh của những lượt thực sự cần.
     */
    private List<CampaignDonationSummaryResponse.Photo> summaryPhotos(UUID campaignId) {
        List<Donation> donations = donationRepository.findForCampaignNewestFirst(
                campaignId, List.of(DonationStatus.PENDING_PICKUP, DonationStatus.HANDED_OVER));
        List<DonationNote> notes = donationNoteRepository.findByCampaign_IdOrderByCreatedAtDesc(campaignId);
        Map<String, String> firstPhotoByProductId = loadFirstPhotoUrls(donations);

        List<SummaryPhotoSource> sources = new ArrayList<>(donations.size() + notes.size());
        donations.forEach(d -> sources.add(new SummaryPhotoSource(d.getCreatedAt(), d, null)));
        notes.forEach(n -> sources.add(new SummaryPhotoSource(n.getCreatedAt(), null, n)));
        sources.sort(Comparator.comparing(SummaryPhotoSource::createdAt,
                Comparator.nullsLast(Comparator.reverseOrder())));

        Map<String, String> kindByUrl = new LinkedHashMap<>();
        for (SummaryPhotoSource source : sources) {
            if (kindByUrl.size() >= SUMMARY_PHOTO_LIMIT) {
                break;
            }
            if (source.note() != null) {
                addSummaryPhotos(kindByUrl, source.note().getPhotoUrls(), "NOTE");
            } else if (source.donation().getSource() == DonationSource.CONSIGNED_ITEM) {
                Product product = source.donation().getProduct();
                String url = product == null ? null : firstPhotoByProductId.get(product.getId());
                addSummaryPhotos(kindByUrl, url == null ? List.of() : List.of(url), "CONSIGNED");
            } else {
                addSummaryPhotos(kindByUrl, source.donation().getPhotoUrls(), "DIRECT");
                addSummaryPhotos(kindByUrl, imagesEmbeddedInNote(source.donation().getNote()), "DIRECT");
            }
        }
        return kindByUrl.entrySet().stream()
                .map(e -> new CampaignDonationSummaryResponse.Photo(e.getKey(), e.getValue()))
                .toList();
    }

    private static void addSummaryPhotos(Map<String, String> kindByUrl, List<String> urls, String kind) {
        if (urls == null) {
            return;
        }
        for (String url : urls) {
            if (kindByUrl.size() >= SUMMARY_PHOTO_LIMIT) {
                return;
            }
            if (StringUtils.hasText(url)) {
                kindByUrl.putIfAbsent(url, kind);
            }
        }
    }

    static List<String> imagesEmbeddedInNote(String note) {
        if (!StringUtils.hasText(note)) {
            return List.of();
        }
        List<String> urls = new ArrayList<>();
        Matcher matcher = NOTE_IMAGE.matcher(note);
        while (matcher.find()) {
            urls.add(matcher.group(1));
        }
        return urls;
    }

    private boolean requireDonorNameOrAnonymous(Boolean isAnonymousFlag, String donorName) {
        boolean anonymous = Boolean.TRUE.equals(isAnonymousFlag);
        if (!anonymous && !StringUtils.hasText(donorName)) {
            throw new BadRequestException("Vui lòng nhập tên người quyên góp hoặc chọn ẩn danh.");
        }
        return anonymous;
    }

    private DonationNoteResponse saveDonationNote(OrganizationProfile organization, Campaign campaign,
                                                   String donorName, boolean anonymous, String note,
                                                   List<String> photoUrls) {
        moderation.check(organization.getAccountId(), "DONATION_NOTE", note);
        DonationNote donationNote = DonationNote.builder()
                .organization(organization)
                .campaign(campaign)
                .donorName(anonymous ? null : donorName)
                .isAnonymous(anonymous)
                .note(note)
                .photoUrls(photoUrls)
                .createdAt(Instant.now())
                .build();
        donationNoteRepository.save(donationNote);

        return toNoteResponse(donationNote);
    }

    private static DonationNoteResponse toNoteResponse(DonationNote donationNote) {
        Campaign campaign = donationNote.getCampaign();
        return DonationNoteResponse.builder()
                .id(donationNote.getId().toString())
                .campaignId(campaign == null ? null : campaign.getId().toString())
                .donorName(donationNote.getDonorName())
                .isAnonymous(Boolean.TRUE.equals(donationNote.getIsAnonymous()))
                .note(donationNote.getNote())
                // Copy trong transaction: photoUrls là PersistentBag lazy, để nguyên thì Jackson đọc sau khi
                // Session đóng (open-in-view tắt) → LazyInitializationException, đúng lỗi B54.
                .photoUrls(donationNote.getPhotoUrls() == null ? List.of() : List.copyOf(donationNote.getPhotoUrls()))
                .createdAt(donationNote.getCreatedAt())
                .updatedAt(donationNote.getUpdatedAt())
                .build();
    }

    private Campaign resolveOwnCampaign(UUID organizationAccountId, String rawCampaignId) {
        if (!StringUtils.hasText(rawCampaignId)) {
            return null;
        }
        UUID campaignId;
        try {
            campaignId = UUID.fromString(rawCampaignId.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(CAMPAIGN_NOT_FOUND);
        }
        return campaignRepository.findById(campaignId)
                .filter(c -> c.getOrganization().getAccountId().equals(organizationAccountId))
                .orElseThrow(() -> new IllegalArgumentException(CAMPAIGN_NOT_FOUND));
    }

    private Campaign requireOwnCampaign(UUID organizationAccountId, String rawCampaignId) {
        if (!StringUtils.hasText(rawCampaignId)) {
            throw new IllegalArgumentException(CAMPAIGN_NOT_FOUND);
        }
        return resolveOwnCampaign(organizationAccountId, rawCampaignId);
    }

    private void requireVerifiedOrganizationAccount(UUID organizationAccountId) {
        organizationProfileRepository.findById(organizationAccountId)
                .filter(o -> o.getVerificationStatus() == VerificationStatus.VERIFIED)
                .orElseThrow(() -> new ForbiddenException("Bạn không có quyền truy cập."));
    }

    private Warehouse requireOwnWarehouse(Account moderator, UUID warehouseId, String notFoundMessage) {
        Warehouse warehouse = warehouseRepository.findById(warehouseId)
                .orElseThrow(() -> new IllegalArgumentException(notFoundMessage));

        if (moderator.getWarehouse() == null) {
            throw new AppException(ErrorCode.MODERATOR_NO_WAREHOUSE);
        }
        if (!moderator.getWarehouse().getId().equals(warehouseId)) {
            throw new IllegalArgumentException(notFoundMessage);
        }
        return warehouse;
    }

    private Map<String, String> loadFirstPhotoUrls(List<Donation> donations) {
        Set<String> productIds = donations.stream()
                .filter(d -> d.getSource() == DonationSource.CONSIGNED_ITEM && d.getProduct() != null)
                .map(d -> d.getProduct().getId())
                .collect(Collectors.toSet());
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return productPhotoRepository.findByProduct_IdInOrderByDisplayOrderAscIdAsc(productIds).stream()
                .collect(Collectors.toMap(
                        photo -> photo.getProduct().getId(),
                        ProductPhoto::getImageUrl,
                        (first, ignored) -> first));
    }

    private static DonationResponse toResponse(Donation donation, Map<UUID, ModeratorProfile> moderatorProfiles,
                                               Map<String, String> photoByProductId) {
        String moderatorCode = null;
        if (donation.getRecordedBy() != null) {
            ModeratorProfile profile = moderatorProfiles.get(donation.getRecordedBy().getId());
            moderatorCode = profile != null ? profile.getModeratorCode() : null;
        }
        return toResponse(donation, moderatorCode, photoByProductId);
    }

    private static DonationResponse toResponse(Donation donation, String moderatorCode,
                                               Map<String, String> photoByProductId) {
        OrganizationProfile organization = donation.getCampaign() == null
                ? null : donation.getCampaign().getOrganization();
        OrganizationProfile recipient = donation.getHandedOverToOrganization();
        Product product = donation.getProduct();
        return DonationResponse.builder()
                .id(donation.getId().toString())
                .warehouseId(donation.getWarehouse().getId().toString())
                .warehouseName(donation.getWarehouse().getName())
                .campaignId(donation.getCampaign() == null ? null : donation.getCampaign().getId().toString())
                .campaignTitle(donation.getCampaign() == null ? null : donation.getCampaign().getTitle())
                .donorName(donation.getDonorName())
                .isAnonymous(Boolean.TRUE.equals(donation.getIsAnonymous()))
                .heldAt(donation.getHeldAt())
                .holdReason(donation.getHoldReason())
                .reassignedFromCampaignTitle(donation.getReassignedFromCampaignTitle())
                .reassignedAt(donation.getReassignedAt())
                .note(donation.getNote())
                .photoUrls(List.copyOf(donation.getPhotoUrls()))
                .status(donation.getStatus().name())
                .source(donation.getSource().name())
                .recordedBy(moderatorCode)
                .organizationId(organization == null ? null : organization.getAccountId().toString())
                .organizationName(organization == null ? null : organization.getDisplayName())
                .handedOverToOrganizationName(recipient == null ? null : recipient.getDisplayName())
                .productId(product == null ? null : product.getId())
                .productName(product == null ? null : product.getName())
                .product(donation.getSource() == DonationSource.CONSIGNED_ITEM && product != null
                        ? DonationProductResponse.builder()
                                .id(product.getId())
                                .name(product.getName())
                                .sku(product.getId())
                                .photoUrl(photoByProductId.get(product.getId()))
                                .build()
                        : null)
                .handedOverAt(donation.getHandedOverAt())
                .createdAt(donation.getCreatedAt())
                .build();
    }
}
