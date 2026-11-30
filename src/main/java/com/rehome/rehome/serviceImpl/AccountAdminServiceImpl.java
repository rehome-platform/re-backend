package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.service.DonationService;
import com.rehome.rehome.service.ViolationReportService;
import com.rehome.rehome.repository.CommunityPostRepository;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.rehome.rehome.dto.response.AccountStatusResponse;
import com.rehome.rehome.dto.response.AdminAccountResponse;
import com.rehome.rehome.dto.response.PageResponse;
import com.rehome.rehome.entity.auth.MemberProfile;
import com.rehome.rehome.entity.auth.ModeratorProfile;
import com.rehome.rehome.entity.auth.OrganizationProfile;
import com.rehome.rehome.entity.audit.AuditLog;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.AccountStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.CampaignRepository;
import com.rehome.rehome.entity.enums.CampaignStatus;
import com.rehome.rehome.repository.AuditLogRepository;
import com.rehome.rehome.repository.MemberProfileRepository;
import com.rehome.rehome.repository.ModeratorProfileRepository;
import com.rehome.rehome.repository.OrganizationProfileRepository;
import com.rehome.rehome.service.AccountAdminService;
import com.rehome.rehome.service.RefreshTokenService;
import com.rehome.rehome.util.AdminDateRange;
import com.rehome.rehome.util.PhoneNumbers;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AccountAdminServiceImpl implements AccountAdminService {

    private final AccountRepository accountRepository;
    private final CampaignRepository campaignRepository;
    private final CommunityPostRepository communityPostRepository;
    private final DonationService donationService;
    private final ViolationReportService violationReportService;
    private final RefreshTokenService refreshTokenService;
    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;
    private final MemberProfileRepository memberProfileRepository;
    private final ModeratorProfileRepository moderatorProfileRepository;
    private final OrganizationProfileRepository organizationProfileRepository;

    private static final int MAX_PAGE_SIZE = 100;

    private static final String DEFAULT_SORT_PROPERTY = "createdAt";
    private static final Set<String> SORTABLE_PROPERTIES = Set.of("createdAt", "status");

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AdminAccountResponse> search(String search, Role role, AccountStatus status,
                                                     String from, String to,
                                                     String sortBy, String sortDir, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        String keyword = PhoneNumbers.toSearchKeyword(search == null ? "" : search.trim().toLowerCase(Locale.ROOT));
        String pattern = "%" + keyword + "%";
        AdminDateRange range = AdminDateRange.optional(from, to);

        Page<Account> result = accountRepository.searchForAdmin(role, status, pattern, range.from(), range.to(),
                PageRequest.of(safePage, safeSize, buildSort(sortBy, sortDir)));

        List<UUID> ids = result.getContent().stream().map(Account::getId).toList();
        Map<UUID, MemberProfile> members = memberProfileRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(MemberProfile::getAccountId, Function.identity()));
        Map<UUID, ModeratorProfile> moderators = moderatorProfileRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(ModeratorProfile::getAccountId, Function.identity()));
        Map<UUID, OrganizationProfile> organizations = organizationProfileRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(OrganizationProfile::getAccountId, Function.identity()));

        return PageResponse.from(result.map(a -> toAdminResponse(a, members, moderators, organizations)));
    }

    static Sort buildSort(String sortBy, String sortDir) {
        String property = sortBy != null && SORTABLE_PROPERTIES.contains(sortBy.trim())
                ? sortBy.trim() : DEFAULT_SORT_PROPERTY;
        Sort.Direction direction = sortDir != null && "asc".equalsIgnoreCase(sortDir.trim())
                ? Sort.Direction.ASC : Sort.Direction.DESC;
        Sort sort = Sort.by(direction, property);
        return DEFAULT_SORT_PROPERTY.equals(property)
                ? sort
                : sort.and(Sort.by(Sort.Direction.DESC, DEFAULT_SORT_PROPERTY));
    }

    private AdminAccountResponse toAdminResponse(Account a,
                                                 Map<UUID, MemberProfile> members,
                                                 Map<UUID, ModeratorProfile> moderators,
                                                 Map<UUID, OrganizationProfile> organizations) {
        String fullName = null;
        String code = null;
        MemberProfile member = members.get(a.getId());
        ModeratorProfile moderator = moderators.get(a.getId());
        OrganizationProfile organization = organizations.get(a.getId());
        if (member != null) {
            fullName = member.getFullName();
            code = member.getMemberCode();
        } else if (moderator != null) {
            fullName = moderator.getFullName();
            code = moderator.getModeratorCode();
        } else if (organization != null) {
            fullName = organization.getDisplayName();
        }
        return AdminAccountResponse.builder()
                .accountId(a.getId())
                .email(a.getEmail())
                .phone(a.getPhone())
                .role(a.getRole())
                .status(a.getStatus())
                .fullName(fullName)
                .code(code)
                .banReason(a.getBanReason())
                .banSuggestionDismissed(a.getBanSuggestionDismissedAt() != null)
                .banSuggestionDismissedAt(a.getBanSuggestionDismissedAt())
                .createdAt(a.getCreatedAt())
                .build();
    }

    @Override
    @Transactional
    public AccountStatusResponse ban(Account admin, UUID targetId, String reason) {
        Account target = accountRepository.findByIdForUpdate(targetId)
                .orElseThrow(() -> new AppException(ErrorCode.ACCOUNT_NOT_FOUND));

        if (target.getRole() == Role.ADMIN || target.getId().equals(admin.getId())) {
            throw new AppException(ErrorCode.CANNOT_BAN_ADMIN_OR_SELF);
        }
        if (admin.getRole() == Role.MODERATOR && target.getRole() != Role.ORGANIZATION) {
            throw new org.springframework.security.access.AccessDeniedException("Moderator chỉ được khóa tổ chức.");
        }

        if (target.getStatus() == AccountStatus.BANNED) {
            throw new AppException(ErrorCode.ACCOUNT_ALREADY_BANNED);
        }

        AccountStatus beforeStatus = target.getStatus();
        target.setStatus(AccountStatus.BANNED);
        target.setBanReason(reason.trim());
        accountRepository.save(target);

        if (target.getRole() == Role.ORGANIZATION) {
            campaignRepository.hideCampaignsByOrganization(targetId, CampaignStatus.HIDDEN);
            communityPostRepository.hidePostsOfBannedOrganization(targetId);
            donationService.holdPendingDonations(targetId);
            violationReportService.resolvePendingForBannedOrganization(admin, targetId);
        }

        refreshTokenService.revokeAllAccountTokens(target);

        ObjectNode detail = objectMapper.createObjectNode();
        detail.put("reason", target.getBanReason());
        detail.put("beforeStatus", beforeStatus.name());
        detail.put("afterStatus", target.getStatus().name());
        writeAudit(admin, "BAN_ACCOUNT", target, detail);

        return toResponse(target);
    }

    @Override
    @Transactional(readOnly = true)
    public com.rehome.rehome.dto.response.BanPreviewResponse banPreview(Account admin, UUID targetId) {
        if (admin == null || admin.getRole() != Role.ADMIN) {
            throw new org.springframework.security.access.AccessDeniedException("Chỉ Admin được xem trước thao tác khóa tài khoản.");
        }
        Account target = accountRepository.findById(targetId)
                .orElseThrow(() -> new AppException(ErrorCode.ACCOUNT_NOT_FOUND));
        boolean forbidden = target.getRole() == Role.ADMIN || targetId.equals(admin.getId());
        boolean canBan = !forbidden && target.getStatus() != AccountStatus.BANNED;
        String message = forbidden ? ErrorCode.CANNOT_BAN_ADMIN_OR_SELF.getDefaultMessage()
                : target.getStatus() == AccountStatus.BANNED ? ErrorCode.ACCOUNT_ALREADY_BANNED.getDefaultMessage()
                : "Tài khoản sẽ bị khóa và các phiên đăng nhập sẽ bị thu hồi.";
        java.util.List<String> effects = !canBan ? java.util.List.of()
                : target.getRole() == Role.ORGANIZATION ? java.util.List.of(
                        "Thu hồi các phiên đăng nhập của tài khoản.",
                        "Ẩn chiến dịch và bài viết của tổ chức.",
                        "Tạm giữ các khoản quyên góp đang chờ và xử lý báo cáo vi phạm liên quan.")
                : java.util.List.of("Thu hồi các phiên đăng nhập của tài khoản.");
        return new com.rehome.rehome.dto.response.BanPreviewResponse(
                targetId, target.getRole(), target.getStatus(), canBan, message, effects);
    }

    @Override
    @Transactional
    public AccountStatusResponse unban(Account admin, UUID targetId) {
        Account target = accountRepository.findByIdForUpdate(targetId)
                .orElseThrow(() -> new AppException(ErrorCode.ACCOUNT_NOT_FOUND));

        if (target.getStatus() != AccountStatus.BANNED) {
            throw new AppException(ErrorCode.ACCOUNT_NOT_BANNED);
        }

        ObjectNode detail = objectMapper.createObjectNode();
        detail.put("previousReason", target.getBanReason());
        detail.put("beforeStatus", target.getStatus().name());

        target.setStatus(AccountStatus.ACTIVE);
        target.setBanReason(null);
        accountRepository.save(target);

        if (target.getRole() == Role.ORGANIZATION) {
            Instant now = Instant.now();
            for (var campaign : campaignRepository.findByOrganization_AccountIdAndStatusBeforeOrganizationBanIsNotNull(targetId)) {
                boolean reopen = campaign.getStatusBeforeOrganizationBan() == CampaignStatus.OPEN
                        && campaign.getEndTime().isAfter(now);
                campaign.setStatus(reopen ? CampaignStatus.OPEN : CampaignStatus.CLOSED);
                campaign.setStatusBeforeOrganizationBan(null);
                if (reopen) {
                    donationService.restoreCampaignDonations(campaign.getId());
                }
            }
        }

        detail.put("afterStatus", target.getStatus().name());
        writeAudit(admin, "UNBAN_ACCOUNT", target, detail);

        return toResponse(target);
    }

    private void writeAudit(Account admin, String action, Account target, ObjectNode detail) {
        auditLogRepository.save(AuditLog.builder()
                .actorAccount(admin)
                .actionType(action)
                .targetType("ACCOUNT")
                .targetId(target.getId().toString())
                .detail(detail)
                .build());
    }

    private AccountStatusResponse toResponse(Account account) {
        return AccountStatusResponse.builder()
                .accountId(account.getId().toString())
                .status(account.getStatus())
                .banReason(account.getBanReason())
                .build();
    }
}
