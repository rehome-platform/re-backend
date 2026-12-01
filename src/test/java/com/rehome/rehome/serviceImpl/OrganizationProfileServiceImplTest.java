package com.rehome.rehome.serviceImpl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.rehome.rehome.constant.SystemConfigKeys;
import com.rehome.rehome.dto.request.CreateLegalChangeRequestRequest;
import com.rehome.rehome.dto.request.RejectLegalChangeRequest;
import com.rehome.rehome.dto.request.RejectOrganizationRequest;
import com.rehome.rehome.dto.request.UpdateOrganizationProfileRequest;
import com.rehome.rehome.dto.request.organization.RegisterOrganizationRequest;
import com.rehome.rehome.dto.response.LegalChangeRequestResponse;
import com.rehome.rehome.dto.response.OrganizationNearbyCampaignResponse;
import com.rehome.rehome.dto.response.OrganizationNearbyResponse;
import com.rehome.rehome.dto.response.OrganizationProfileResponse;
import com.rehome.rehome.dto.response.PageResponse;
import com.rehome.rehome.dto.response.OrganizationProfileUpdateResponse;
import com.rehome.rehome.dto.response.OrganizationPublicProfileResponse;
import com.rehome.rehome.dto.response.OrganizationRejectResponse;
import com.rehome.rehome.dto.response.OrganizationVerificationResponse;
import com.rehome.rehome.dto.response.OrganizationVerifyResponse;
import com.rehome.rehome.dto.response.OrganizationResubmitResponse;
import com.rehome.rehome.dto.response.RegisterOrganizationResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.auth.OrganizationDocument;
import com.rehome.rehome.entity.auth.OrganizationLegalChangeRequest;
import com.rehome.rehome.entity.auth.OrganizationProfile;
import com.rehome.rehome.entity.auth.OrganizationRepresentative;
import com.rehome.rehome.entity.marketplace.Campaign;
import com.rehome.rehome.entity.marketplace.Follow;
import com.rehome.rehome.entity.enums.CampaignStatus;
import com.rehome.rehome.entity.enums.LegalChangeRequestStatus;
import com.rehome.rehome.entity.enums.OrganizationType;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.enums.VerificationStatus;
import com.rehome.rehome.entity.enums.QueueType;
import com.rehome.rehome.service.QueueService;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.BadRequestException;
import com.rehome.rehome.exception.ConflictException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.entity.enums.NotificationTargetType;
import com.rehome.rehome.entity.enums.NotificationType;
import com.rehome.rehome.mapper.OrganizationLegalChangeMapper;
import com.rehome.rehome.mapper.OrganizationProfileMapper;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.CampaignRepository;
import com.rehome.rehome.repository.FollowRepository;
import com.rehome.rehome.repository.OrganizationLegalChangeRequestRepository;
import com.rehome.rehome.repository.OrganizationProfileRepository;
import com.rehome.rehome.service.NotificationService;
import com.rehome.rehome.service.SystemConfigReader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationProfileServiceImplTest {

    @Mock private OrganizationProfileRepository organizationProfileRepository;
    @Mock private OrganizationProfileMapper organizationProfileMapper;
    @Mock private AccountRepository accountRepository;
    @Mock private QueueService queueService;
    @Mock private FollowRepository followRepository;
    @Mock private OrganizationLegalChangeRequestRepository organizationLegalChangeRequestRepository;
    @Mock private OrganizationLegalChangeMapper organizationLegalChangeMapper;
    @Mock private NotificationService notificationService;
    @Mock private CampaignRepository campaignRepository;
    @Mock private SystemConfigReader systemConfigReader;

    @Mock private com.rehome.rehome.service.ContentModerationService moderation;

    @org.mockito.Mock com.rehome.rehome.component.AuditLogger auditLogger;

    @InjectMocks private OrganizationServiceImpl service;

    private static final String RAW_EMAIL = "  Org@Mail.COM ";
    private static final String NORMALIZED_EMAIL = "org@mail.com";
    private static final String TAX_CODE = "0123456789";

    // ---------- helpers ----------

    private Account account(UUID id, Role role) {
        return Account.builder().id(id).role(role).build();
    }

    private RegisterOrganizationRequest request() {
        RegisterOrganizationRequest r = new RegisterOrganizationRequest();
        r.setContactEmail(RAW_EMAIL);
        r.setTaxCode(TAX_CODE);
        return r;
    }

    private void assertAppError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(expected));
    }

    // =====================================================================
    // registerOrganization
    // =====================================================================

    @Test
    void register_rejectsModeratedContentBeforePersistence() {
        UUID id = UUID.randomUUID();
        RegisterOrganizationRequest req = request();
        org.mockito.Mockito.doThrow(new AppException(ErrorCode.CONTENT_VIOLATION))
                .when(moderation).check(id, "ORGANIZATION_PROFILE", req.getDisplayName(), req.getDescription());

        assertAppError(() -> service.registerOrganization(id, req), ErrorCode.CONTENT_VIOLATION);

        verifyNoInteractions(accountRepository, organizationProfileRepository, queueService);
    }

    @Test
    void register_success() {
        UUID id = UUID.randomUUID();
        Account account = account(id, Role.ORGANIZATION);
        RegisterOrganizationRequest req = request();
        OrganizationProfile entity = new OrganizationProfile();
        RegisterOrganizationResponse response = new RegisterOrganizationResponse();

        when(accountRepository.findById(id)).thenReturn(Optional.of(account));
        when(organizationProfileRepository.existsByAccountId(id)).thenReturn(false);
        when(organizationProfileRepository.existsByContactEmailIgnoreCase(NORMALIZED_EMAIL)).thenReturn(false);
        when(organizationProfileRepository.existsByTaxCode(TAX_CODE)).thenReturn(false);
        when(organizationProfileMapper.toEntity(req)).thenReturn(entity);
        when(organizationProfileMapper.toResponse(entity)).thenReturn(response);

        RegisterOrganizationResponse result = service.registerOrganization(id, req);

        assertThat(result).isSameAs(response);

        ArgumentCaptor<OrganizationProfile> captor = ArgumentCaptor.forClass(OrganizationProfile.class);
        verify(organizationProfileRepository).save(captor.capture());
        OrganizationProfile saved = captor.getValue();

        assertThat(saved.getAccount()).isSameAs(account);
        assertThat(saved.getContactEmail()).isEqualTo(NORMALIZED_EMAIL);
        assertThat(saved.getVerificationStatus()).isEqualTo(VerificationStatus.PENDING);
        verify(queueService).enqueue(QueueType.ORG_VERIFICATION, id.toString(), null);
    }

    @Test
    void register_accountNotFound_throwsUnauthorized() {
        UUID id = UUID.randomUUID();
        when(accountRepository.findById(id)).thenReturn(Optional.empty());

        assertAppError(() -> service.registerOrganization(id, request()), ErrorCode.UNAUTHORIZED);

        verifyNoInteractions(organizationProfileRepository, organizationProfileMapper);
    }

    @Test
    void register_accountIsNotOrganization_throws() {
        UUID id = UUID.randomUUID();
        when(accountRepository.findById(id)).thenReturn(Optional.of(account(id, Role.MEMBER)));

        assertAppError(() -> service.registerOrganization(id, request()), ErrorCode.NOT_ORGANIZATION_ACCOUNT);

        verifyNoInteractions(organizationProfileRepository, organizationProfileMapper);
    }

    @Test
    void register_profileAlreadyExists_throws() {
        UUID id = UUID.randomUUID();
        when(accountRepository.findById(id)).thenReturn(Optional.of(account(id, Role.ORGANIZATION)));
        when(organizationProfileRepository.existsByAccountId(id)).thenReturn(true);

        assertAppError(() -> service.registerOrganization(id, request()),
                ErrorCode.ORGANIZATION_PROFILE_ALREADY_EXISTS);

        verify(organizationProfileRepository, never()).save(any());
    }

    @Test
    void register_emailTaken_throws() {
        UUID id = UUID.randomUUID();
        when(accountRepository.findById(id)).thenReturn(Optional.of(account(id, Role.ORGANIZATION)));
        when(organizationProfileRepository.existsByAccountId(id)).thenReturn(false);
        when(organizationProfileRepository.existsByContactEmailIgnoreCase(NORMALIZED_EMAIL)).thenReturn(true);

        assertAppError(() -> service.registerOrganization(id, request()),
                ErrorCode.ORGANIZATION_EMAIL_TAKEN);

        verify(organizationProfileRepository, never()).save(any());
    }

    @Test
    void register_taxCodeTaken_throws() {
        UUID id = UUID.randomUUID();
        when(accountRepository.findById(id)).thenReturn(Optional.of(account(id, Role.ORGANIZATION)));
        when(organizationProfileRepository.existsByAccountId(id)).thenReturn(false);
        when(organizationProfileRepository.existsByContactEmailIgnoreCase(NORMALIZED_EMAIL)).thenReturn(false);
        when(organizationProfileRepository.existsByTaxCode(TAX_CODE)).thenReturn(true);

        assertAppError(() -> service.registerOrganization(id, request()),
                ErrorCode.ORGANIZATION_TAX_CODE_TAKEN);

        verify(organizationProfileRepository, never()).save(any());
    }

    // =====================================================================
    // resubmit
    // =====================================================================

    @Test
    void resubmit_success() {
        UUID id = UUID.randomUUID();
        Account account = account(id, Role.ORGANIZATION);
        RegisterOrganizationRequest req = request();

        OrganizationProfile profile = new OrganizationProfile();
        profile.setVerificationStatus(VerificationStatus.REJECTED);

        when(organizationProfileRepository.findByAccountId(id)).thenReturn(Optional.of(profile));
        when(organizationProfileRepository.existsByContactEmailIgnoreCaseAndAccountIdNot(NORMALIZED_EMAIL, id))
                .thenReturn(false);
        when(organizationProfileRepository.existsByTaxCodeAndAccountIdNot(TAX_CODE, id)).thenReturn(false);

        OrganizationResubmitResponse result = service.resubmit(account, req);

        assertThat(result).isNotNull();
        assertThat(profile.getVerificationStatus()).isEqualTo(VerificationStatus.PENDING);
        verify(organizationProfileMapper).updateEntity(req, profile);
        verify(organizationProfileRepository).save(profile);
        verify(queueService).enqueue(QueueType.ORG_VERIFICATION, id.toString(), null);
    }

    @Test
    void resubmit_profileNotFound_throws() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findByAccountId(id)).thenReturn(Optional.empty());

        assertAppError(() -> service.resubmit(account(id, Role.ORGANIZATION), request()),
                ErrorCode.ORGANIZATION_PROFILE_NOT_FOUND);

        verifyNoInteractions(organizationProfileMapper);
        verify(organizationProfileRepository, never()).save(any());
    }

    @ParameterizedTest
    @EnumSource(value = VerificationStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "REJECTED")
    void resubmit_statusNotRejected_throws(VerificationStatus status) {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = new OrganizationProfile();
        profile.setVerificationStatus(status);

        when(organizationProfileRepository.findByAccountId(id)).thenReturn(Optional.of(profile));

        assertAppError(() -> service.resubmit(account(id, Role.ORGANIZATION), request()),
                ErrorCode.ORGANIZATION_NOT_REJECTED);

        assertThat(profile.getVerificationStatus()).isEqualTo(status);   // không bị đổi
        verifyNoInteractions(organizationProfileMapper);
        verify(organizationProfileRepository, never()).save(any());
    }

    @Test
    void resubmit_emailTakenByAnother_throws() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = new OrganizationProfile();
        profile.setVerificationStatus(VerificationStatus.REJECTED);

        when(organizationProfileRepository.findByAccountId(id)).thenReturn(Optional.of(profile));
        when(organizationProfileRepository.existsByContactEmailIgnoreCaseAndAccountIdNot(NORMALIZED_EMAIL, id))
                .thenReturn(true);

        assertAppError(() -> service.resubmit(account(id, Role.ORGANIZATION), request()),
                ErrorCode.ORGANIZATION_EMAIL_TAKEN);

        assertThat(profile.getVerificationStatus()).isEqualTo(VerificationStatus.REJECTED);
        verifyNoInteractions(organizationProfileMapper);
        verify(organizationProfileRepository, never()).save(any());
    }

    @Test
    void resubmit_taxCodeTakenByAnother_throws() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = new OrganizationProfile();
        profile.setVerificationStatus(VerificationStatus.REJECTED);

        when(organizationProfileRepository.findByAccountId(id)).thenReturn(Optional.of(profile));
        when(organizationProfileRepository.existsByContactEmailIgnoreCaseAndAccountIdNot(NORMALIZED_EMAIL, id))
                .thenReturn(false);
        when(organizationProfileRepository.existsByTaxCodeAndAccountIdNot(TAX_CODE, id)).thenReturn(true);

        assertAppError(() -> service.resubmit(account(id, Role.ORGANIZATION), request()),
                ErrorCode.ORGANIZATION_TAX_CODE_TAKEN);

        assertThat(profile.getVerificationStatus()).isEqualTo(VerificationStatus.REJECTED);
        verifyNoInteractions(organizationProfileMapper);
        verify(organizationProfileRepository, never()).save(any());
    }

    // =====================================================================
    // getMyProfile  (MỚI)
    // =====================================================================

    private OrganizationProfile.OrganizationProfileBuilder baseProfile(UUID id) {
        return OrganizationProfile.builder()
                .accountId(id)
                .legalName("Hội Chia Sẻ")
                .displayName("Chia Sẻ")
                .orgType("NGO")
                .taxCode(TAX_CODE)
                .operationScope("PROVINCE")
                .address("1 Lê Lợi, Q1, TP.HCM")
                .contactPhone("0900000000")
                .contactEmail(NORMALIZED_EMAIL)
                .website("https://chiase.org")
                .description("Tổ chức thiện nguyện")
                .logoUrl("https://cdn/logo.png")
                .donationPointName("Điểm nhận Q1")
                .donationPointAddress("2 Nguyễn Huệ, Q1, TP.HCM")
                .donationPointLatitude(new BigDecimal("10.7769000"))
                .donationPointLongitude(new BigDecimal("106.7009000"))
                .donationPointReceivingHours("8:00-17:00 T2-T6")
                .donationPointContactPhone("0911111111");
    }

    @Test
    void getMyProfile_notSubmitted_returnsAllNull() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.empty());

        OrganizationProfileResponse res = service.getMyProfile(id);

        assertThat(res).isNotNull();
        assertThat(res.getVerificationStatus()).isNull();
        assertThat(res).hasAllNullFieldsOrProperties();
    }

    @Test
    void getMyProfile_notSubmitted_doesNotReadCampaignQuota() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.empty());

        OrganizationProfileResponse res = service.getMyProfile(id);

        assertThat(res.getMaxConcurrentCampaigns()).isNull();
        assertThat(res.getRunningCampaigns()).isNull();
        verifyNoInteractions(systemConfigReader);
        verify(campaignRepository, never()).countByOrganization_AccountIdAndStatus(any(), any());
    }

    @Test
    void getMyProfile_returnsCampaignQuota_maxFromConfig_runningCountsOpenCampaigns() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id)
                .verificationStatus(VerificationStatus.VERIFIED)
                .build();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));
        when(systemConfigReader.getInt(SystemConfigKeys.MAX_CONCURRENT_CAMPAIGNS,
                SystemConfigKeys.DEFAULT_MAX_CONCURRENT_CAMPAIGNS)).thenReturn(3);
        when(campaignRepository.countByOrganization_AccountIdAndStatus(id, CampaignStatus.OPEN)).thenReturn(2L);

        OrganizationProfileResponse res = service.getMyProfile(id);

        assertThat(res.getMaxConcurrentCampaigns()).isEqualTo(3);
        assertThat(res.getRunningCampaigns()).isEqualTo(2L);
    }

    @Test
    void getMyProfile_pending_returnsSubmittedProfile() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id)
                .verificationStatus(VerificationStatus.PENDING)
                .build();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        OrganizationProfileResponse res = service.getMyProfile(id);

        assertThat(res.getVerificationStatus()).isEqualTo(VerificationStatus.PENDING);
        assertThat(res.getRejectionReason()).isNull();
        assertThat(res.getVerifiedAt()).isNull();
        assertThat(res).extracting("displayName", "logoUrl", "legalName", "orgType", "taxCode",
                        "operationScope", "address", "contactPhone", "contactEmail", "website", "description")
                .containsExactly("Chia Sẻ", "https://cdn/logo.png", "Hội Chia Sẻ", "NGO", TAX_CODE,
                        "PROVINCE", "1 Lê Lợi, Q1, TP.HCM", "0900000000", NORMALIZED_EMAIL,
                        "https://chiase.org", "Tổ chức thiện nguyện");
    }

    @Test
    void getMyProfile_returnsDonationPointInfo() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(baseProfile(id).build()));

        OrganizationProfileResponse res = service.getMyProfile(id);

        assertThat(res.getDonationPointName()).isEqualTo("Điểm nhận Q1");
        assertThat(res.getDonationPointAddress()).isEqualTo("2 Nguyễn Huệ, Q1, TP.HCM");
        assertThat(res.getDonationPointLatitude()).isEqualByComparingTo("10.7769000");
        assertThat(res.getDonationPointLongitude()).isEqualByComparingTo("106.7009000");
        assertThat(res.getDonationPointReceivingHours()).isEqualTo("8:00-17:00 T2-T6");
        assertThat(res.getDonationPointContactPhone()).isEqualTo("0911111111");
    }

    @Test
    void getMyProfile_rejected_returnsRejectionReason() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id)
                .verificationStatus(VerificationStatus.REJECTED)
                .rejectionReason("Ảnh giấy tờ bị mờ")
                .build();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        OrganizationProfileResponse res = service.getMyProfile(id);

        assertThat(res.getVerificationStatus()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(res.getRejectionReason()).isEqualTo("Ảnh giấy tờ bị mờ");
    }

    @Test
    void getMyProfile_verified_returnsVerifiedAt() {
        UUID id = UUID.randomUUID();
        Instant verifiedAt = Instant.parse("2026-10-01T00:00:00Z");
        OrganizationProfile profile = baseProfile(id)
                .verificationStatus(VerificationStatus.VERIFIED)
                .verifiedAt(verifiedAt)
                .build();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        OrganizationProfileResponse res = service.getMyProfile(id);

        assertThat(res.getVerificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(res.getVerifiedAt()).isEqualTo(verifiedAt);
        assertThat(res.getRejectionReason()).isNull();
    }

    @Test
    void getMyProfile_optionalFieldsNull_stillMaps() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id)
                .taxCode(null)
                .website(null)
                .logoUrl(null)
                .donationPointContactPhone(null)
                .build();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        OrganizationProfileResponse res = service.getMyProfile(id);

        assertThat(res.getTaxCode()).isNull();
        assertThat(res.getWebsite()).isNull();
        assertThat(res.getLogoUrl()).isNull();
        assertThat(res.getDonationPointContactPhone()).isNull();
        assertThat(res.getDisplayName()).isEqualTo("Chia Sẻ");
    }

    @Test
    void getMyProfile_onlyQueriesByGivenAccountId() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.empty());

        service.getMyProfile(id);

        verify(organizationProfileRepository).findById(id);
        verifyNoMoreInteractions(organizationProfileRepository);
        verifyNoInteractions(accountRepository, organizationProfileMapper);
    }

    // =====================================================================
    // getPublicProfile  (F-082)
    // =====================================================================

    @Test
    void getPublicProfile_verified_guest_returnsProfileWithFollowingFalse() {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId)
                .verificationStatus(VerificationStatus.VERIFIED)
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));
        when(followRepository.countByOrganization_AccountId(orgId)).thenReturn(7L);

        OrganizationPublicProfileResponse res = service.getPublicProfile(orgId, null);

        assertThat(res.getId()).isEqualTo(orgId.toString());
        assertThat(res.getDisplayName()).isEqualTo("Chia Sẻ");
        assertThat(res.getDescription()).isEqualTo("Tổ chức thiện nguyện");
        assertThat(res.getLogoUrl()).isEqualTo("https://cdn/logo.png");
        assertThat(res.getOrgType()).isEqualTo("NGO");
        assertThat(res.getOperationScope()).isEqualTo("PROVINCE");
        assertThat(res.getDonationPointName()).isEqualTo("Điểm nhận Q1");
        assertThat(res.getFollowerCount()).isEqualTo(7L);
        assertThat(res.isFollowing()).isFalse();
        // Guest không có viewerId -> không cần tra bảng follow để biết đã theo dõi chưa
        verify(followRepository, never()).existsByMember_IdAndOrganization_AccountId(any(), any());
    }

    @Test
    void getPublicProfile_verified_memberFollowing_returnsTrue() {
        UUID orgId = UUID.randomUUID();
        UUID viewerId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId)
                .verificationStatus(VerificationStatus.VERIFIED)
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));
        when(followRepository.existsByMember_IdAndOrganization_AccountId(viewerId, orgId)).thenReturn(true);

        OrganizationPublicProfileResponse res = service.getPublicProfile(orgId, account(viewerId, Role.MEMBER));

        assertThat(res.isFollowing()).isTrue();
    }

    @Test
    void getPublicProfile_verified_memberNotFollowing_returnsFalse() {
        UUID orgId = UUID.randomUUID();
        UUID viewerId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId)
                .verificationStatus(VerificationStatus.VERIFIED)
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));
        when(followRepository.existsByMember_IdAndOrganization_AccountId(viewerId, orgId)).thenReturn(false);

        OrganizationPublicProfileResponse res = service.getPublicProfile(orgId, account(viewerId, Role.MEMBER));

        assertThat(res.isFollowing()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = VerificationStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "VERIFIED")
    void getPublicProfile_notVerified_moderatorViewer_bypassesVerifiedFilter(VerificationStatus status) {
        UUID orgId = UUID.randomUUID();
        UUID moderatorId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId)
                .verificationStatus(status)
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));
        when(followRepository.countByOrganization_AccountId(orgId)).thenReturn(0L);

        OrganizationPublicProfileResponse res = service.getPublicProfile(
                orgId, account(moderatorId, Role.MODERATOR));

        assertThat(res.getId()).isEqualTo(orgId.toString());
    }

    @Test
    void getPublicProfile_notFound_throws() {
        UUID orgId = UUID.randomUUID();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getPublicProfile(orgId, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy tổ chức.");

        verifyNoInteractions(followRepository);
    }

    @ParameterizedTest
    @EnumSource(value = VerificationStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "VERIFIED")
    void getPublicProfile_notVerified_throws(VerificationStatus status) {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId)
                .verificationStatus(status)
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        assertThatThrownBy(() -> service.getPublicProfile(orgId, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy tổ chức.");

        verifyNoInteractions(followRepository);
    }

    // =====================================================================
    // findNearby
    // =====================================================================

    @Test
    void findNearby_returnsVerifiedOrganizationsSortedByDistance() {
        UUID nearId = UUID.randomUUID();
        UUID farId = UUID.randomUUID();
        OrganizationProfile near = baseProfile(nearId).verificationStatus(VerificationStatus.VERIFIED)
                .donationPointLatitude(new BigDecimal("10.7770000"))
                .donationPointLongitude(new BigDecimal("106.7010000"))
                .build();
        OrganizationProfile far = baseProfile(farId).verificationStatus(VerificationStatus.VERIFIED)
                .donationPointLatitude(new BigDecimal("21.0285000"))
                .donationPointLongitude(new BigDecimal("105.8542000"))
                .build();
        when(organizationProfileRepository.findAllByVerificationStatus(VerificationStatus.VERIFIED))
                .thenReturn(List.of(far, near));
        when(campaignRepository.findAllByOrganization_AccountIdInAndStatus(any(), eq(CampaignStatus.OPEN)))
                .thenReturn(List.of());

        List<OrganizationNearbyResponse> result = service.findNearby(10.7769000, 106.7009000);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).id()).isEqualTo(nearId);
        assertThat(result.get(1).id()).isEqualTo(farId);
        assertThat(result.get(0).distanceKm()).isLessThan(result.get(1).distanceKm());
        assertThat(result.get(0).orgType()).isEqualTo("NGO");
        assertThat(result.get(0).donationPointReceivingHours()).isEqualTo("8:00-17:00 T2-T6");
        assertThat(result.get(0).activeCampaigns()).isEmpty();
    }

    @Test
    void findNearby_invalidLatitude_throwsAppException() {
        assertAppError(() -> service.findNearby(999, 106.7009000), ErrorCode.INVALID_COORDINATES);

        verifyNoInteractions(organizationProfileRepository);
    }

    @Test
    void findNearby_includesOnlyOpenCampaignsOfMatchingOrganization() {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile org = baseProfile(orgId).verificationStatus(VerificationStatus.VERIFIED).build();
        UUID campaignId = UUID.randomUUID();
        Instant endTime = Instant.parse("2026-12-01T00:00:00Z");
        Campaign openCampaign = Campaign.builder().id(campaignId).organization(org)
                .status(CampaignStatus.OPEN).endTime(endTime).build();

        when(organizationProfileRepository.findAllByVerificationStatus(VerificationStatus.VERIFIED))
                .thenReturn(List.of(org));
        when(campaignRepository.findAllByOrganization_AccountIdInAndStatus(List.of(orgId), CampaignStatus.OPEN))
                .thenReturn(List.of(openCampaign));

        List<OrganizationNearbyResponse> result = service.findNearby(10.7769000, 106.7009000);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).activeCampaigns())
                .containsExactly(new OrganizationNearbyCampaignResponse(campaignId, endTime));
    }

    // =====================================================================
    // listFollowing
    // =====================================================================

    @Test
    void listFollowing_returnsFollowedOrganizationsWithFollowerCount() {
        UUID memberId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();
        OrganizationProfile organization = baseProfile(orgId).verificationStatus(VerificationStatus.VERIFIED).build();
        com.rehome.rehome.entity.marketplace.Follow follow = com.rehome.rehome.entity.marketplace.Follow.builder()
                .id(UUID.randomUUID())
                .member(account(memberId, Role.MEMBER))
                .organization(organization)
                .build();
        when(followRepository.findByMember_IdOrderByCreatedAtDesc(eq(memberId), any()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(follow)));
        when(followRepository.countByOrganizationIds(List.of(orgId)))
                .thenReturn(List.<Object[]>of(new Object[]{orgId, 4L}));

        PageResponse<OrganizationPublicProfileResponse> result = service.listFollowing(memberId, 0, 20);

        assertThat(result.getContent()).hasSize(1);
        OrganizationPublicProfileResponse res = result.getContent().get(0);
        assertThat(res.getId()).isEqualTo(orgId.toString());
        assertThat(res.getDisplayName()).isEqualTo("Chia Sẻ");
        assertThat(res.isFollowing()).isTrue();
        assertThat(res.getFollowerCount()).isEqualTo(4L);
    }

    @Test
    void listFollowing_noFollows_returnsEmptyPageWithoutCountQuery() {
        UUID memberId = UUID.randomUUID();
        when(followRepository.findByMember_IdOrderByCreatedAtDesc(eq(memberId), any()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of()));

        PageResponse<OrganizationPublicProfileResponse> result = service.listFollowing(memberId, 0, 20);

        assertThat(result.getContent()).isEmpty();
        verify(followRepository, never()).countByOrganizationIds(any());
    }

    // =====================================================================
    // listPublicOrganizations (GET /api/organizations?search=)
    // =====================================================================

    @Test
    void listPublicOrganizations_noSearch_passesEmptyKeyword() {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile organization = baseProfile(orgId).verificationStatus(VerificationStatus.VERIFIED).build();
        when(organizationProfileRepository.search(eq(VerificationStatus.VERIFIED), eq(""), any()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(organization)));
        when(followRepository.countByOrganizationIds(List.of(orgId)))
                .thenReturn(List.<Object[]>of(new Object[]{orgId, 7L}));
        when(followRepository.findFollowedOrganizationIds(any())).thenReturn(List.of(orgId));

        UUID viewerId = UUID.randomUUID();
        PageResponse<OrganizationPublicProfileResponse> result =
                service.listPublicOrganizations(null, viewerId, 0, 20);

        assertThat(result.getContent()).hasSize(1);
        OrganizationPublicProfileResponse res = result.getContent().get(0);
        assertThat(res.getId()).isEqualTo(orgId.toString());
        assertThat(res.getDisplayName()).isEqualTo("Chia Sẻ");
        assertThat(res.getFollowerCount()).isEqualTo(7L);
        assertThat(res.isFollowing()).isTrue();
    }

    @Test
    void listPublicOrganizations_withSearch_normalizesKeywordBeforeQuery() {
        when(organizationProfileRepository.search(eq(VerificationStatus.VERIFIED), eq("chia se"), any()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of()));

        service.listPublicOrganizations("Chia Sẻ", null, 0, 20);

        verify(organizationProfileRepository).search(eq(VerificationStatus.VERIFIED), eq("chia se"), any());
    }

    @Test
    void listPublicOrganizations_guestViewer_isFollowingAlwaysFalse() {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile organization = baseProfile(orgId).verificationStatus(VerificationStatus.VERIFIED).build();
        when(organizationProfileRepository.search(eq(VerificationStatus.VERIFIED), eq(""), any()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(organization)));
        when(followRepository.countByOrganizationIds(List.of(orgId))).thenReturn(List.of());

        PageResponse<OrganizationPublicProfileResponse> result =
                service.listPublicOrganizations(null, null, 0, 20);

        assertThat(result.getContent().get(0).isFollowing()).isFalse();
        verify(followRepository, never()).findFollowedOrganizationIds(any());
    }

    @Test
    void listPublicOrganizations_empty_returnsEmptyPageWithoutFollowerCountQuery() {
        when(organizationProfileRepository.search(eq(VerificationStatus.VERIFIED), eq(""), any()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of()));

        PageResponse<OrganizationPublicProfileResponse> result =
                service.listPublicOrganizations(null, UUID.randomUUID(), 0, 20);

        assertThat(result.getContent()).isEmpty();
        verify(followRepository, never()).countByOrganizationIds(any());
    }

    // =====================================================================
    // follow / unfollow  (F-085)
    // =====================================================================

    @Test
    void follow_notYetFollowing_savesNewFollow() {
        UUID orgId = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId).verificationStatus(VerificationStatus.VERIFIED).build();
        Account member = account(memberId, Role.MEMBER);

        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));
        when(followRepository.existsByMember_IdAndOrganization_AccountId(memberId, orgId)).thenReturn(false);
        when(accountRepository.findById(memberId)).thenReturn(Optional.of(member));

        service.follow(memberId, orgId);

        ArgumentCaptor<Follow> captor = ArgumentCaptor.forClass(Follow.class);
        verify(followRepository).save(captor.capture());
        assertThat(captor.getValue().getMember()).isSameAs(member);
        assertThat(captor.getValue().getOrganization()).isSameAs(profile);
    }

    @Test
    void follow_alreadyFollowing_isIdempotent_doesNotSaveAgain() {
        UUID orgId = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId).verificationStatus(VerificationStatus.VERIFIED).build();

        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));
        when(followRepository.existsByMember_IdAndOrganization_AccountId(memberId, orgId)).thenReturn(true);

        service.follow(memberId, orgId);

        verify(followRepository, never()).save(any());
        verifyNoInteractions(accountRepository);
    }

    @Test
    void follow_organizationNotFound_throws() {
        UUID orgId = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.follow(memberId, orgId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy tổ chức.");

        verifyNoInteractions(followRepository, accountRepository);
    }

    @ParameterizedTest
    @EnumSource(value = VerificationStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "VERIFIED")
    void follow_organizationNotVerified_throws(VerificationStatus status) {
        UUID orgId = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId).verificationStatus(status).build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        assertThatThrownBy(() -> service.follow(memberId, orgId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy tổ chức.");

        verifyNoInteractions(followRepository, accountRepository);
    }

    @Test
    void unfollow_existingFollow_deletesIt() {
        UUID orgId = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();
        Follow follow = Follow.builder().id(UUID.randomUUID()).build();

        when(organizationProfileRepository.existsById(orgId)).thenReturn(true);
        when(followRepository.findByMember_IdAndOrganization_AccountId(memberId, orgId))
                .thenReturn(Optional.of(follow));

        service.unfollow(memberId, orgId);

        verify(followRepository).delete(follow);
    }

    @Test
    void unfollow_notFollowing_isIdempotent_doesNotThrow() {
        UUID orgId = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();

        when(organizationProfileRepository.existsById(orgId)).thenReturn(true);
        when(followRepository.findByMember_IdAndOrganization_AccountId(memberId, orgId))
                .thenReturn(Optional.empty());

        service.unfollow(memberId, orgId);

        verify(followRepository, never()).delete(any());
    }

    @Test
    void unfollow_organizationNotFound_throws() {
        UUID orgId = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();
        when(organizationProfileRepository.existsById(orgId)).thenReturn(false);

        assertThatThrownBy(() -> service.unfollow(memberId, orgId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy tổ chức.");

        verifyNoInteractions(followRepository);
    }

    // =====================================================================
    // updateMyProfile  (F-096)
    // =====================================================================

    @Test
    void updateMyProfile_onlyProvidedFieldChanges() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id).build();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        OrganizationProfileUpdateResponse res = service.updateMyProfile(id,
                new UpdateOrganizationProfileRequest(null, null, "Mô tả mới", null, null));

        assertThat(profile.getDescription()).isEqualTo("Mô tả mới");
        // Các field không truyền phải giữ nguyên
        assertThat(profile.getLogoUrl()).isEqualTo("https://cdn/logo.png");
        assertThat(profile.getContactPhone()).isEqualTo("0900000000");
        assertThat(profile.getDonationPointReceivingHours()).isEqualTo("8:00-17:00 T2-T6");

        assertThat(res.getId()).isEqualTo(id.toString());
        assertThat(res.getDescription()).isEqualTo("Mô tả mới");
        verify(organizationProfileRepository).save(profile);
    }

    @Test
    void updateMyProfile_allFields_areUpdated() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id).build();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        OrganizationProfileUpdateResponse res = service.updateMyProfile(id,
                new UpdateOrganizationProfileRequest("Hội Chia Sẻ Mới",
                        "https://cdn/logo-v2.png", "Mô tả mới", "0988888888", "9:00-18:00 T2-T7"));

        assertThat(res.getDisplayName()).isEqualTo("Hội Chia Sẻ Mới");
        assertThat(res.getLogoUrl()).isEqualTo("https://cdn/logo-v2.png");
        assertThat(res.getDescription()).isEqualTo("Mô tả mới");
        assertThat(res.getContactPhone()).isEqualTo("0988888888");
        assertThat(res.getDonationPointReceivingHours()).isEqualTo("9:00-18:00 T2-T7");
    }

    @Test
    @DisplayName("OP-02: sửa displayName áp dụng ngay, không cần Moderator duyệt")
    void updateMyProfile_displayName_appliedImmediately() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id).build();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        service.updateMyProfile(id,
                new UpdateOrganizationProfileRequest("Tên hiển thị mới", null, null, null, null));

        assertThat(profile.getDisplayName()).isEqualTo("Tên hiển thị mới");
        verify(organizationProfileRepository).save(profile);
    }

    @Test
    void updateMyProfile_blankDisplayName_doesNotOverwrite() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id).build();
        String originalDisplayName = profile.getDisplayName();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        service.updateMyProfile(id, new UpdateOrganizationProfileRequest("   ", null, null, null, null));

        assertThat(profile.getDisplayName()).isEqualTo(originalDisplayName);
    }

    @Test
    void updateMyProfile_blankValues_doNotOverwrite() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id).build();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        // description/contactPhone/giờ nhận là NOT NULL -> chuỗi rỗng coi như không truyền
        service.updateMyProfile(id, new UpdateOrganizationProfileRequest("  ", "  ", "", "   ", ""));

        assertThat(profile.getDescription()).isEqualTo("Tổ chức thiện nguyện");
        assertThat(profile.getContactPhone()).isEqualTo("0900000000");
        assertThat(profile.getDonationPointReceivingHours()).isEqualTo("8:00-17:00 T2-T6");
        assertThat(profile.getLogoUrl()).isEqualTo("https://cdn/logo.png");
    }

    @Test
    void updateMyProfile_emptyRequest_keepsEverything() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id).build();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        OrganizationProfileUpdateResponse res = service.updateMyProfile(id,
                new UpdateOrganizationProfileRequest(null, null, null, null, null));

        assertThat(res.getDescription()).isEqualTo("Tổ chức thiện nguyện");
        assertThat(res.getContactPhone()).isEqualTo("0900000000");
    }

    @Test
    void updateMyProfile_doesNotTouchLegalOrVerificationFields() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id)
                .verificationStatus(VerificationStatus.VERIFIED)
                .build();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        service.updateMyProfile(id, new UpdateOrganizationProfileRequest(null, null, "Mô tả mới", null, null));

        // Thông tin pháp lý đi qua luồng duyệt riêng (F-097), không đổi ở đây
        assertThat(profile.getLegalName()).isEqualTo("Hội Chia Sẻ");
        assertThat(profile.getTaxCode()).isEqualTo(TAX_CODE);
        assertThat(profile.getVerificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
    }

    @Test
    void updateMyProfile_profileNotFound_throws() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.empty());

        assertAppError(() -> service.updateMyProfile(id,
                        new UpdateOrganizationProfileRequest(null, null, "Mô tả mới", null, null)),
                ErrorCode.ORGANIZATION_PROFILE_NOT_FOUND);

        verify(organizationProfileRepository, never()).save(any());
    }

    // =====================================================================
    // requestLegalChange  (F-097)
    // =====================================================================

    private JsonNode proposedChanges() {
        return JsonNodeFactory.instance.objectNode()
                .put("legalName", "Quỹ Chia Sẻ Yêu Thương 2");
    }

    @Test
    void requestLegalChange_success_savesPendingAndEnqueuesForModerator() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id).build();
        JsonNode changes = proposedChanges();

        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));
        when(organizationLegalChangeRequestRepository.save(any())).thenAnswer(invocation -> {
            OrganizationLegalChangeRequest saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });

        LegalChangeRequestResponse res = service.requestLegalChange(id,
                new CreateLegalChangeRequestRequest(changes));

        ArgumentCaptor<OrganizationLegalChangeRequest> captor =
                ArgumentCaptor.forClass(OrganizationLegalChangeRequest.class);
        verify(organizationLegalChangeRequestRepository).save(captor.capture());
        OrganizationLegalChangeRequest saved = captor.getValue();

        assertThat(saved.getOrganization()).isSameAs(profile);
        assertThat(saved.getProposedChanges()).isSameAs(changes);
        assertThat(saved.getStatus()).isEqualTo(LegalChangeRequestStatus.PENDING);

        assertThat(res.getId()).isEqualTo(saved.getId().toString());
        assertThat(res.getStatus()).isEqualTo("PENDING");

        // Mỗi yêu cầu là 1 việc riêng trong hàng đợi, refId là id của yêu cầu
        verify(queueService).enqueue(QueueType.LEGAL_CHANGE, saved.getId().toString(), null);
    }

    @Test
    void requestLegalChange_doesNotApplyChangesImmediately() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id).build();

        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));
        when(organizationLegalChangeRequestRepository.save(any())).thenAnswer(invocation -> {
            OrganizationLegalChangeRequest saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });

        service.requestLegalChange(id, new CreateLegalChangeRequestRequest(proposedChanges()));

        // Khác API 117: thông tin pháp lý chỉ đổi sau khi Moderator duyệt
        assertThat(profile.getLegalName()).isEqualTo("Hội Chia Sẻ");
        verify(organizationProfileRepository, never()).save(any());
    }

    @Test
    void requestLegalChange_nullProposedChanges_throwsBadRequest() {
        assertThatThrownBy(() -> service.requestLegalChange(UUID.randomUUID(),
                new CreateLegalChangeRequestRequest(null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("proposedChanges là bắt buộc.");

        verifyNoInteractions(organizationProfileRepository, organizationLegalChangeRequestRepository,
                queueService);
    }

    @Test
    void requestLegalChange_emptyObject_throwsBadRequest() {
        assertThatThrownBy(() -> service.requestLegalChange(UUID.randomUUID(),
                new CreateLegalChangeRequestRequest(JsonNodeFactory.instance.objectNode())))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("proposedChanges là bắt buộc.");

        verifyNoInteractions(organizationProfileRepository, organizationLegalChangeRequestRepository,
                queueService);
    }

    @Test
    void requestLegalChange_jsonNull_throwsBadRequest() {
        assertThatThrownBy(() -> service.requestLegalChange(UUID.randomUUID(),
                new CreateLegalChangeRequestRequest(NullNode.getInstance())))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("proposedChanges là bắt buộc.");

        verifyNoInteractions(organizationProfileRepository, organizationLegalChangeRequestRepository,
                queueService);
    }

    @Test
    void requestLegalChange_profileNotFound_throws() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.empty());

        assertAppError(() -> service.requestLegalChange(id,
                        new CreateLegalChangeRequestRequest(proposedChanges())),
                ErrorCode.ORGANIZATION_PROFILE_NOT_FOUND);

        verify(organizationLegalChangeRequestRepository, never()).save(any());
        verifyNoInteractions(queueService);
    }

    @Test
    @DisplayName("OP-05: đang có 1 yêu cầu PENDING -> 409 có code, không tạo thêm")
    void requestLegalChange_alreadyPending_throwsConflictWithCode() {
        UUID id = UUID.randomUUID();
        when(organizationLegalChangeRequestRepository.existsByOrganization_AccountIdAndStatus(
                id, LegalChangeRequestStatus.PENDING)).thenReturn(true);

        assertAppError(() -> service.requestLegalChange(id,
                        new CreateLegalChangeRequestRequest(proposedChanges())),
                ErrorCode.LEGAL_CHANGE_REQUEST_ALREADY_PENDING);

        verifyNoInteractions(organizationProfileRepository, queueService);
        verify(organizationLegalChangeRequestRepository, never()).save(any());
    }

    // =====================================================================
    // getLatestLegalChangeRequest  (OP-05)
    // =====================================================================

    @Test
    void getLatestLegalChangeRequest_returnsMostRecentWithDecidedAt() {
        UUID id = UUID.randomUUID();
        OrganizationLegalChangeRequest r = OrganizationLegalChangeRequest.builder()
                .id(UUID.randomUUID())
                .proposedChanges(proposedChanges())
                .status(LegalChangeRequestStatus.REJECTED)
                .rejectReason("Ảnh CCCD mờ, chụp lại")
                .createdAt(Instant.parse("2026-11-01T00:00:00Z"))
                .reviewedAt(Instant.parse("2026-11-02T00:00:00Z"))
                .build();
        when(organizationLegalChangeRequestRepository
                .findFirstByOrganization_AccountIdOrderByCreatedAtDesc(id))
                .thenReturn(Optional.of(r));

        var res = service.getLatestLegalChangeRequest(id);

        assertThat(res.getId()).isEqualTo(r.getId().toString());
        assertThat(res.getStatus()).isEqualTo("REJECTED");
        assertThat(res.getProposedChanges()).isSameAs(r.getProposedChanges());
        assertThat(res.getRejectReason()).isEqualTo("Ảnh CCCD mờ, chụp lại");
        assertThat(res.getCreatedAt()).isEqualTo(Instant.parse("2026-11-01T00:00:00Z"));
        assertThat(res.getDecidedAt()).isEqualTo(Instant.parse("2026-11-02T00:00:00Z"));
    }

    @Test
    void getLatestLegalChangeRequest_pending_decidedAtIsNull() {
        UUID id = UUID.randomUUID();
        OrganizationLegalChangeRequest r = OrganizationLegalChangeRequest.builder()
                .id(UUID.randomUUID())
                .proposedChanges(proposedChanges())
                .status(LegalChangeRequestStatus.PENDING)
                .createdAt(Instant.parse("2026-11-01T00:00:00Z"))
                .build();
        when(organizationLegalChangeRequestRepository
                .findFirstByOrganization_AccountIdOrderByCreatedAtDesc(id))
                .thenReturn(Optional.of(r));

        var res = service.getLatestLegalChangeRequest(id);

        assertThat(res.getStatus()).isEqualTo("PENDING");
        assertThat(res.getDecidedAt()).isNull();
        assertThat(res.getRejectReason()).isNull();
    }

    @Test
    void getLatestLegalChangeRequest_noneExists_throwsNotFound() {
        UUID id = UUID.randomUUID();
        when(organizationLegalChangeRequestRepository
                .findFirstByOrganization_AccountIdOrderByCreatedAtDesc(id))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getLatestLegalChangeRequest(id))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy yêu cầu đổi thông tin.");
    }

    // =====================================================================
    // getLegalChangeRequestDetail (F-140, Moderator xem chi tiết 1 yêu cầu)
    // =====================================================================

    @Test
    void getLegalChangeRequestDetail_found_returnsFullDetail() {
        UUID requestId = UUID.randomUUID();
        OrganizationLegalChangeRequest r = OrganizationLegalChangeRequest.builder()
                .id(requestId)
                .proposedChanges(proposedChanges())
                .status(LegalChangeRequestStatus.PENDING)
                .createdAt(Instant.parse("2026-11-01T00:00:00Z"))
                .build();
        when(organizationLegalChangeRequestRepository.findById(requestId)).thenReturn(Optional.of(r));

        var res = service.getLegalChangeRequestDetail(requestId);

        assertThat(res.getId()).isEqualTo(requestId.toString());
        assertThat(res.getStatus()).isEqualTo("PENDING");
        assertThat(res.getProposedChanges()).isSameAs(r.getProposedChanges());
        assertThat(res.getDecidedAt()).isNull();
    }

    @Test
    void getLegalChangeRequestDetail_notFound_throws404Message() {
        UUID requestId = UUID.randomUUID();
        when(organizationLegalChangeRequestRepository.findById(requestId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getLegalChangeRequestDetail(requestId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy yêu cầu đổi thông tin.");
    }

    // =====================================================================
    // getVerificationDetail  (F-137)
    // =====================================================================

    private List<String> checklistItems(OrganizationVerificationResponse res) {
        return res.getChecklist().stream()
                .map(OrganizationVerificationResponse.ChecklistItem::getItem)
                .toList();
    }

    private List<String> requiredChecklistItems(OrganizationVerificationResponse res) {
        return res.getChecklist().stream()
                .filter(OrganizationVerificationResponse.ChecklistItem::isRequired)
                .map(OrganizationVerificationResponse.ChecklistItem::getItem)
                .toList();
    }

    @Test
    void getVerificationDetail_returnsProfileAndDocuments() {
        UUID id = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id)
                .orgType(OrganizationType.CHARITY_FUND.name())
                .representative(new OrganizationRepresentative(
                        "Nguyễn Văn B", "Giám đốc", "079123456789",
                        "https://cdn/cccd-front.jpg", "https://cdn/cccd-back.jpg"))
                .build();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        OrganizationVerificationResponse res = service.getVerificationDetail(id);

        assertThat(res.getOrgType()).isEqualTo("CHARITY_FUND");
        assertThat(res.getLegalName()).isEqualTo("Hội Chia Sẻ");
        assertThat(res.getTaxCode()).isEqualTo(TAX_CODE);
        assertThat(res.getRepresentative().getFullName()).isEqualTo("Nguyễn Văn B");
        // F-139: ảnh CCCD cần cho bước đối chiếu tên với giấy phép, nhưng response chỉ trả
        // đường dẫn endpoint có kiểm quyền — URL storage không được lọt ra ngoài
        assertThat(res.getRepresentative().getCccdFrontUrl())
                .isEqualTo("/api/organizations/" + id + "/legal-files/cccd-front");
        assertThat(res.getRepresentative().getCccdBackUrl())
                .isEqualTo("/api/organizations/" + id + "/legal-files/cccd-back");
        assertThat(res.getDocuments()).isEmpty();
    }

    @Test
    void getVerificationDetail_hidesStorageUrls_andNullsLinkWhenImageAlreadyDeleted() {
        UUID id = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(id)
                .orgType(OrganizationType.CHARITY_FUND.name())
                // Ảnh CCCD đã bị job F-139 xóa khi hết hạn giữ, giấy tờ thì còn
                .representative(new OrganizationRepresentative(
                        "Nguyễn Văn B", "Giám đốc", "079123456789", null, null))
                .build();
        profile.setDocuments(new ArrayList<>(List.of(OrganizationDocument.builder()
                .id(documentId)
                .docType("FUND_LICENSE")
                .fileUrl("https://res.cloudinary.com/demo/image/upload/v1/organization-documents/a.jpg")
                .build())));
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(profile));

        OrganizationVerificationResponse res = service.getVerificationDetail(id);

        assertThat(res.getRepresentative().getCccdFrontUrl()).isNull();
        assertThat(res.getRepresentative().getCccdBackUrl()).isNull();
        assertThat(res.getDocuments().get(0).getFileUrl())
                .isEqualTo("/api/organizations/" + id + "/legal-files/documents/" + documentId);
        assertThat(res.getDocuments().get(0).getFileUrl()).doesNotContain("cloudinary");
    }

    @Test
    void getVerificationDetail_charityFund_requiresFundLicence() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(
                baseProfile(id).orgType(OrganizationType.CHARITY_FUND.name()).build()));

        OrganizationVerificationResponse res = service.getVerificationDetail(id);

        assertThat(checklistItems(res))
                .contains("Giấy phép thành lập và công nhận điều lệ quỹ");
    }

    @Test
    void getVerificationDetail_schoolClub_requiresThreeHostEntityDocuments() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(
                baseProfile(id).orgType(OrganizationType.SCHOOL_CLUB.name()).build()));

        OrganizationVerificationResponse res = service.getVerificationDetail(id);

        // CLB trực thuộc phải mượn pháp nhân của chủ quản (OVERVIEW mục 9)
        assertThat(checklistItems(res)).contains(
                "Giấy tờ pháp nhân của tổ chức chủ quản",
                "Quyết định thành lập câu lạc bộ",
                "Văn bản cử người phụ trách");
    }

    @Test
    void getVerificationDetail_socialProtectionCenter_requiresTwoLicences() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(
                baseProfile(id).orgType(OrganizationType.SOCIAL_PROTECTION_CENTER.name()).build()));

        OrganizationVerificationResponse res = service.getVerificationDetail(id);

        assertThat(checklistItems(res)).contains(
                "Giấy chứng nhận đăng ký thành lập",
                "Giấy phép hoạt động");
    }

    @Test
    void getVerificationDetail_unknownOrgType_fallsBackToGenericChecklist() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(
                baseProfile(id).orgType("MA_LA_KHONG_CO_TRONG_ENUM").build()));

        OrganizationVerificationResponse res = service.getVerificationDetail(id);

        // orgType lưu dạng String nên mã lạ vẫn phải ra checklist dùng được
        assertThat(checklistItems(res)).contains("Giấy tờ thành lập do cơ quan có thẩm quyền cấp");
    }

    @Test
    void getVerificationDetail_withTaxCode_requiresTaxLookupNotPhoneCall() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(
                baseProfile(id).orgType(OrganizationType.NGO.name()).taxCode(TAX_CODE).build()));

        OrganizationVerificationResponse res = service.getVerificationDetail(id);

        assertThat(requiredChecklistItems(res)).contains(
                "Đối chiếu tên, địa chỉ, tình trạng hoạt động theo mã số thuế trên tracuunnt.gdt.gov.vn");
        assertThat(requiredChecklistItems(res)).doesNotContain(
                "Gọi điện hoặc gửi email tới số và địa chỉ công khai của tổ chức để xác nhận đúng họ nộp hồ sơ");
    }

    @Test
    void getVerificationDetail_withoutTaxCode_requiresPhoneCallNotTaxLookup() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(
                baseProfile(id).orgType(OrganizationType.SCHOOL_CLUB.name()).taxCode(null).build()));

        OrganizationVerificationResponse res = service.getVerificationDetail(id);

        // Không có MST thì trọng số dồn sang gọi điện xác nhận (OVERVIEW mục 9, dòng 549)
        assertThat(requiredChecklistItems(res)).contains(
                "Gọi điện hoặc gửi email tới số và địa chỉ công khai của tổ chức để xác nhận đúng họ nộp hồ sơ");
        assertThat(requiredChecklistItems(res)).doesNotContain(
                "Đối chiếu tên, địa chỉ, tình trạng hoạt động theo mã số thuế trên tracuunnt.gdt.gov.vn");
    }

    @Test
    void getVerificationDetail_mediaCheckIsOptional() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.of(
                baseProfile(id).orgType(OrganizationType.NGO.name()).build()));

        OrganizationVerificationResponse res = service.getVerificationDetail(id);

        assertThat(requiredChecklistItems(res)).doesNotContain(
                "Tìm tên tổ chức trên báo chí và mạng xã hội xem có dấu hiệu lừa đảo");
        assertThat(checklistItems(res)).contains(
                "Tìm tên tổ chức trên báo chí và mạng xã hội xem có dấu hiệu lừa đảo");
    }

    @Test
    void getVerificationDetail_notFound_throws() {
        UUID id = UUID.randomUUID();
        when(organizationProfileRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getVerificationDetail(id))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy tổ chức.");
    }

    // =====================================================================
    // verifyOrganization  (F-138)
    // =====================================================================

    private OrganizationRepresentative representativeWithCccd() {
        return new OrganizationRepresentative("Nguyễn Văn B", "Giám đốc", "079123456789",
                "https://cdn/cccd-front.jpg", "https://cdn/cccd-back.jpg");
    }

    private List<OrganizationDocument> documents(int count) {
        return java.util.stream.IntStream.range(0, count)
                .mapToObj(i -> OrganizationDocument.builder()
                        .id(UUID.randomUUID())
                        .docType("OPERATING_LICENSE_" + i)
                        .fileUrl("https://cdn/licence-" + i + ".pdf")
                        .build())
                .collect(java.util.stream.Collectors.toList());
    }

    // CHARITY_FUND cần 1 giấy tờ (OVERVIEW mục 9)
    private OrganizationProfile completeCharityFundProfile(UUID id, VerificationStatus status) {
        return baseProfile(id)
                .orgType(OrganizationType.CHARITY_FUND.name())
                .verificationStatus(status)
                .representative(representativeWithCccd())
                .documents(documents(1))
                .build();
    }

    @Test
    void verifyOrganization_completeDossier_marksVerified() {
        UUID orgId = UUID.randomUUID();
        UUID moderatorId = UUID.randomUUID();
        Account moderator = account(moderatorId, Role.MODERATOR);
        OrganizationProfile profile = completeCharityFundProfile(orgId, VerificationStatus.PENDING);
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        OrganizationVerifyResponse res = service.verifyOrganization(moderator, orgId, "  Đã đối chiếu bản gốc  ");

        assertThat(profile.getVerificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(profile.getVerifiedBy()).isSameAs(moderator);
        assertThat(profile.getVerifiedAt()).isNotNull();
        assertThat(profile.getVerificationNote()).isEqualTo("Đã đối chiếu bản gốc");
        assertThat(res.getVerificationNote()).isEqualTo("Đã đối chiếu bản gốc");
        assertThat(com.rehome.rehome.dto.response.OrganizationVerificationResponse.from(profile).getVerificationNote())
                .isEqualTo("Đã đối chiếu bản gốc");

        assertThat(res.getId()).isEqualTo(orgId.toString());
        assertThat(res.getVerificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(res.getVerifiedBy()).isEqualTo(moderatorId.toString());
        assertThat(res.getVerifiedAt()).isNotNull();

        verify(organizationProfileRepository).save(profile);
        // Đóng việc trong hàng đợi để Moderator khác không nhận lại hồ sơ
        verify(queueService).dequeue(QueueType.ORG_VERIFICATION, orgId.toString());
        // Báo cho tổ chức biết kết quả xác minh, kèm deep-link mở màn hồ sơ tổ chức
        verify(notificationService).notify(
                isNull(), eq(NotificationType.VERIFICATION_RESULT), any(), any(),
                eq(NotificationTargetType.ORGANIZATION), eq(orgId), isNull());
    }

    @Test
    void verifyOrganization_rejectedProfile_canBeVerifiedAndReasonCleared() {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = completeCharityFundProfile(orgId, VerificationStatus.REJECTED);
        profile.setRejectionReason("Ảnh giấy tờ bị mờ");
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        service.verifyOrganization(account(UUID.randomUUID(), Role.MODERATOR), orgId);

        assertThat(profile.getVerificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(profile.getRejectionReason()).isNull();
    }

    @Test
    void verifyOrganization_alreadyVerified_keepsOriginalAuditor() {
        UUID orgId = UUID.randomUUID();
        UUID firstModeratorId = UUID.randomUUID();
        Instant originalVerifiedAt = Instant.parse("2026-10-01T00:00:00Z");
        OrganizationProfile profile = completeCharityFundProfile(orgId, VerificationStatus.VERIFIED);
        profile.setVerifiedBy(account(firstModeratorId, Role.MODERATOR));
        profile.setVerifiedAt(originalVerifiedAt);
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        OrganizationVerifyResponse res =
                service.verifyOrganization(account(UUID.randomUUID(), Role.MODERATOR), orgId);

        // Không đóng dấu lại: giữ nguyên ai đã kết luận và lúc nào
        assertThat(res.getVerifiedBy()).isEqualTo(firstModeratorId.toString());
        assertThat(res.getVerifiedAt()).isEqualTo(originalVerifiedAt);
        verify(organizationProfileRepository, never()).save(any());
        verify(queueService).requireNotClaimedByOther(eq(QueueType.ORG_VERIFICATION),
                eq(orgId.toString()), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(OrganizationType.class)
    void verifyOrganization_oneCombinedPdfIsEnoughForEveryOrganizationType(OrganizationType orgType) {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId)
                .orgType(orgType.name())
                .verificationStatus(VerificationStatus.PENDING)
                .representative(representativeWithCccd())
                .documents(documents(1))
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        service.verifyOrganization(account(UUID.randomUUID(), Role.MODERATOR), orgId);

        assertThat(profile.getVerificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        verify(organizationProfileRepository).save(profile);
        verify(queueService).dequeue(QueueType.ORG_VERIFICATION, orgId.toString());
    }

    @Test
    void verifyOrganization_noDocumentsAtAll_throwsChecklistIncomplete() {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId)
                .orgType(OrganizationType.CHARITY_FUND.name())
                .verificationStatus(VerificationStatus.PENDING)
                .representative(representativeWithCccd())
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        assertThatThrownBy(() -> service.verifyOrganization(account(UUID.randomUUID(), Role.MODERATOR), orgId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("CHECKLIST_INCOMPLETE: thiếu tệp giấy tờ pháp lý.");
    }

    @Test
    void verifyOrganization_missingCccdImages_throwsChecklistIncomplete() {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId)
                .orgType(OrganizationType.CHARITY_FUND.name())
                .verificationStatus(VerificationStatus.PENDING)
                // Thiếu ảnh CCCD thì không đối chiếu được tên với giấy phép
                .representative(new OrganizationRepresentative(
                        "Nguyễn Văn B", "Giám đốc", "079123456789", null, null))
                .documents(documents(1))
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        assertThatThrownBy(() -> service.verifyOrganization(account(UUID.randomUUID(), Role.MODERATOR), orgId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("CHECKLIST_INCOMPLETE: thiếu ảnh CCCD mặt trước hoặc mặt sau của người đại diện.");

        verify(organizationProfileRepository, never()).save(any());
    }

    @Test
    void verifyOrganization_missingBothLegalFileAndRepresentativeGivesCombinedError() {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId).verificationStatus(VerificationStatus.PENDING).build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        assertThatThrownBy(() -> service.verifyOrganization(account(UUID.randomUUID(), Role.MODERATOR), orgId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("CHECKLIST_INCOMPLETE: cần có ít nhất 1 tệp giấy tờ pháp lý và đủ ảnh CCCD 2 mặt của người đại diện.")
                .hasFieldOrPropertyWithValue("code", "CHECKLIST_INCOMPLETE");

        verify(organizationProfileRepository, never()).save(any());
        verify(queueService).requireNotClaimedByOther(eq(QueueType.ORG_VERIFICATION),
                eq(orgId.toString()), any());
        verifyNoInteractions(notificationService);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {" ", "\t"})
    void verifyOrganization_documentRowsWithoutAFileAreNotEnough(String fileUrl) {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = completeCharityFundProfile(orgId, VerificationStatus.PENDING);
        profile.setDocuments(List.of(
                OrganizationDocument.builder().fileUrl(fileUrl).build(),
                OrganizationDocument.builder().fileUrl("  ").build()));
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        assertThatThrownBy(() -> service.verifyOrganization(account(UUID.randomUUID(), Role.MODERATOR), orgId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("CHECKLIST_INCOMPLETE: thiếu tệp giấy tờ pháp lý.")
                .hasFieldOrPropertyWithValue("code", "CHECKLIST_INCOMPLETE");
        verify(organizationProfileRepository, never()).save(any());
        verify(queueService).requireNotClaimedByOther(eq(QueueType.ORG_VERIFICATION),
                eq(orgId.toString()), any());
        verifyNoInteractions(notificationService);
    }

    @Test
    void verifyOrganization_acceptsOneValidFileAmongEmptyDocumentRows() {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = completeCharityFundProfile(orgId, VerificationStatus.PENDING);
        profile.setDocuments(List.of(OrganizationDocument.builder().fileUrl("  ").build(),
                OrganizationDocument.builder().fileUrl("combined-legal.pdf").build()));
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        service.verifyOrganization(account(UUID.randomUUID(), Role.MODERATOR), orgId);

        assertThat(profile.getVerificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        verify(organizationProfileRepository).save(profile);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(value = {"NULL,back", "front,NULL", "' ',back", "front,' '"}, nullValues = "NULL")
    void verifyOrganization_requiresBothNonBlankCccdSides(String front, String back) {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = completeCharityFundProfile(orgId, VerificationStatus.PENDING);
        profile.setRepresentative(new OrganizationRepresentative("Nguyễn Văn B", "Giám đốc", "079123456789", front, back));
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        assertThatThrownBy(() -> service.verifyOrganization(account(UUID.randomUUID(), Role.MODERATOR), orgId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("CHECKLIST_INCOMPLETE: thiếu ảnh CCCD mặt trước hoặc mặt sau của người đại diện.")
                .hasFieldOrPropertyWithValue("code", "CHECKLIST_INCOMPLETE");
        verify(organizationProfileRepository, never()).save(any());
        verify(queueService).requireNotClaimedByOther(eq(QueueType.ORG_VERIFICATION),
                eq(orgId.toString()), any());
        verifyNoInteractions(notificationService);
    }

    @Test
    void verifyOrganization_notFound_throws() {
        UUID orgId = UUID.randomUUID();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.verifyOrganization(account(UUID.randomUUID(), Role.MODERATOR), orgId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy tổ chức.");

        verifyNoInteractions(queueService);
    }

    // =====================================================================
    // rejectOrganization  (F-138)
    // =====================================================================

    @Test
    void rejectOrganization_success_storesReasonAndStamps() {
        UUID orgId = UUID.randomUUID();
        UUID moderatorId = UUID.randomUUID();
        Account moderator = account(moderatorId, Role.MODERATOR);
        OrganizationProfile profile = baseProfile(orgId)
                .verificationStatus(VerificationStatus.PENDING)
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        OrganizationRejectResponse res = service.rejectOrganization(moderator, orgId,
                new RejectOrganizationRequest("Giấy phép hoạt động đã hết hạn"));

        assertThat(profile.getVerificationStatus()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(profile.getRejectionReason()).isEqualTo("Giấy phép hoạt động đã hết hạn");
        // "ai kết luận, lúc nào" áp dụng cho cả từ chối
        assertThat(profile.getVerifiedBy()).isSameAs(moderator);
        assertThat(profile.getVerifiedAt()).isNotNull();
        // rejectedAt tách riêng khỏi verifiedAt để mobile không đọc nhầm ngày từ chối
        assertThat(profile.getRejectedAt()).isNotNull();

        assertThat(res.getId()).isEqualTo(orgId.toString());
        assertThat(res.getVerificationStatus()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(res.getRejectionReason()).isEqualTo("Giấy phép hoạt động đã hết hạn");
        assertThat(res.getRejectedAt()).isEqualTo(profile.getRejectedAt());

        verify(organizationProfileRepository).save(profile);
        verify(queueService).dequeue(QueueType.ORG_VERIFICATION, orgId.toString());
        verify(notificationService).notify(
                isNull(), eq(NotificationType.VERIFICATION_RESULT), any(), any(),
                eq(NotificationTargetType.ORGANIZATION), eq(orgId), isNull());
    }

    @Test
    void rejectOrganization_withDocumentDecisions_marksEachDocumentAccepted() {
        UUID orgId = UUID.randomUUID();
        OrganizationDocument goodDoc = OrganizationDocument.builder()
                .id(UUID.randomUUID()).docType("FUND_LICENSE").build();
        OrganizationDocument badDoc = OrganizationDocument.builder()
                .id(UUID.randomUUID()).docType("CCCD_COPY").build();
        OrganizationProfile profile = baseProfile(orgId)
                .verificationStatus(VerificationStatus.PENDING)
                .documents(new ArrayList<>(List.of(goodDoc, badDoc)))
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        RejectOrganizationRequest request = new RejectOrganizationRequest(
                "Ảnh CCCD bị mờ",
                List.of(
                        new RejectOrganizationRequest.DocumentDecision(goodDoc.getId(), true),
                        new RejectOrganizationRequest.DocumentDecision(badDoc.getId(), false)));

        service.rejectOrganization(account(UUID.randomUUID(), Role.MODERATOR), orgId, request);

        assertThat(goodDoc.getAccepted()).isTrue();
        assertThat(badDoc.getAccepted()).isFalse();
    }

    @Test
    void rejectOrganization_unknownDocumentId_throwsBadRequest() {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId)
                .verificationStatus(VerificationStatus.PENDING)
                .documents(new ArrayList<>())
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        RejectOrganizationRequest request = new RejectOrganizationRequest(
                "Thiếu giấy tờ",
                List.of(new RejectOrganizationRequest.DocumentDecision(UUID.randomUUID(), false)));

        assertThatThrownBy(() -> service.rejectOrganization(
                account(UUID.randomUUID(), Role.MODERATOR), orgId, request))
                .isInstanceOf(BadRequestException.class);

        verify(organizationProfileRepository, never()).save(any());
    }

    @Test
    void rejectOrganization_doesNotNeedCompleteDossier() {
        UUID orgId = UUID.randomUUID();
        // Hồ sơ thiếu giấy tờ vẫn phải từ chối được — đó mới là lý do để từ chối
        OrganizationProfile profile = baseProfile(orgId)
                .orgType(OrganizationType.SCHOOL_CLUB.name())
                .verificationStatus(VerificationStatus.PENDING)
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        OrganizationRejectResponse res = service.rejectOrganization(
                account(UUID.randomUUID(), Role.MODERATOR), orgId,
                new RejectOrganizationRequest("Thiếu quyết định thành lập câu lạc bộ"));

        assertThat(res.getVerificationStatus()).isEqualTo(VerificationStatus.REJECTED);
    }

    @Test
    void rejectOrganization_rejectAgain_overwritesReason() {
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId)
                .verificationStatus(VerificationStatus.REJECTED)
                .rejectionReason("Lý do cũ")
                .build();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.of(profile));

        service.rejectOrganization(account(UUID.randomUUID(), Role.MODERATOR), orgId,
                new RejectOrganizationRequest("Lý do mới"));

        assertThat(profile.getRejectionReason()).isEqualTo("Lý do mới");
    }

    @Test
    void rejectOrganization_blankReason_throwsBadRequest() {
        assertThatThrownBy(() -> service.rejectOrganization(
                account(UUID.randomUUID(), Role.MODERATOR), UUID.randomUUID(),
                new RejectOrganizationRequest("   ")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("reason là bắt buộc.");

        verifyNoInteractions(organizationProfileRepository, queueService);
    }

    @Test
    void rejectOrganization_nullReason_throwsBadRequest() {
        assertThatThrownBy(() -> service.rejectOrganization(
                account(UUID.randomUUID(), Role.MODERATOR), UUID.randomUUID(),
                new RejectOrganizationRequest(null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("reason là bắt buộc.");

        verifyNoInteractions(organizationProfileRepository, queueService);
    }

    @Test
    void rejectOrganization_notFound_throws() {
        UUID orgId = UUID.randomUUID();
        when(organizationProfileRepository.findById(orgId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.rejectOrganization(
                account(UUID.randomUUID(), Role.MODERATOR), orgId,
                new RejectOrganizationRequest("Giấy phép đã hết hạn")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy tổ chức.");

        verify(organizationProfileRepository, never()).save(any());
        verifyNoInteractions(queueService);
    }

    // ------------------------------------------------------------------
    // API 131 (F-140): Moderator duyệt / từ chối yêu cầu đổi thông tin pháp lý
    // ------------------------------------------------------------------

    private Account moderator() {
        return Account.builder().id(UUID.randomUUID()).role(Role.MODERATOR).build();
    }

    private OrganizationLegalChangeRequest pendingChangeRequest(UUID requestId, OrganizationProfile profile) {
        return OrganizationLegalChangeRequest.builder()
                .id(requestId)
                .organization(profile)
                .proposedChanges(JsonNodeFactory.instance.objectNode().put("legalName", "Quỹ Chia Sẻ"))
                .status(LegalChangeRequestStatus.PENDING)
                .build();
    }

    @Test
    void approveLegalChange_appliesChangesAndClosesQueueItem() {
        UUID requestId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();
        Account moderator = moderator();
        OrganizationProfile profile = baseProfile(orgId).taxCode(null).build();
        OrganizationLegalChangeRequest changeRequest = pendingChangeRequest(requestId, profile);
        when(organizationLegalChangeRequestRepository.findById(requestId))
                .thenReturn(Optional.of(changeRequest));
        when(organizationLegalChangeMapper.apply(changeRequest.getProposedChanges(), profile))
                .thenReturn(false);

        Instant before = Instant.now();
        LegalChangeRequestResponse res = service.approveLegalChange(moderator, requestId);

        assertThat(res.getId()).isEqualTo(requestId.toString());
        assertThat(res.getStatus()).isEqualTo("APPROVED");
        assertThat(changeRequest.getStatus()).isEqualTo(LegalChangeRequestStatus.APPROVED);
        assertThat(changeRequest.getReviewedBy()).isSameAs(moderator);
        assertThat(changeRequest.getReviewedAt()).isAfterOrEqualTo(before);
        assertThat(changeRequest.getRejectReason()).isNull();

        verify(organizationProfileRepository).save(profile);
        verify(organizationLegalChangeRequestRepository).save(changeRequest);
        // Việc đã kết luận thì rời hàng đợi
        verify(queueService).dequeue(QueueType.LEGAL_CHANGE, requestId.toString());
        verify(notificationService).notify(
                isNull(), eq(NotificationType.VERIFICATION_RESULT), any(), any(),
                eq(NotificationTargetType.LEGAL_CHANGE), eq(requestId), isNull());
    }

    @Test
    void approveLegalChange_resetsRetentionClock_whenChangeBringsNewLegalImages() {
        UUID requestId = UUID.randomUUID();
        Account moderator = moderator();
        Instant oldVerifiedAt = Instant.parse("2026-01-01T00:00:00Z");
        OrganizationProfile profile = baseProfile(UUID.randomUUID())
                .taxCode(null)
                .verificationStatus(VerificationStatus.VERIFIED)
                .verifiedAt(oldVerifiedAt)
                .build();
        OrganizationLegalChangeRequest changeRequest = pendingChangeRequest(requestId, profile);
        when(organizationLegalChangeRequestRepository.findById(requestId))
                .thenReturn(Optional.of(changeRequest));
        when(organizationLegalChangeMapper.apply(any(), any())).thenReturn(true);

        Instant before = Instant.now();
        service.approveLegalChange(moderator, requestId);

        // Không đặt lại mốc thì job F-139 xóa ngay ảnh vừa nộp, vì mốc cũ đã quá hạn giữ
        assertThat(profile.getVerifiedAt()).isAfterOrEqualTo(before);
        assertThat(profile.getVerifiedBy()).isSameAs(moderator);
        // Đổi thông tin pháp lý đã qua duyệt nên hồ sơ vẫn là VERIFIED
        assertThat(profile.getVerificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
    }

    @Test
    void approveLegalChange_keepsVerifiedAt_whenNoNewImages() {
        UUID requestId = UUID.randomUUID();
        Instant oldVerifiedAt = Instant.parse("2026-01-01T00:00:00Z");
        Account verifier = Account.builder().id(UUID.randomUUID()).role(Role.MODERATOR).build();
        OrganizationProfile profile = baseProfile(UUID.randomUUID())
                .taxCode(null)
                .verifiedBy(verifier)
                .verifiedAt(oldVerifiedAt)
                .build();
        OrganizationLegalChangeRequest changeRequest = pendingChangeRequest(requestId, profile);
        when(organizationLegalChangeRequestRepository.findById(requestId))
                .thenReturn(Optional.of(changeRequest));
        when(organizationLegalChangeMapper.apply(any(), any())).thenReturn(false);

        service.approveLegalChange(moderator(), requestId);

        // Đổi tên không mang ảnh mới -> không được kéo dài thời hạn giữ ảnh cũ
        assertThat(profile.getVerifiedAt()).isEqualTo(oldVerifiedAt);
        assertThat(profile.getVerifiedBy()).isSameAs(verifier);
    }

    @Test
    void approveLegalChange_throwsConflict_whenNewTaxCodeBelongsToAnotherOrganization() {
        UUID requestId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(orgId).build();
        OrganizationLegalChangeRequest changeRequest = pendingChangeRequest(requestId, profile);
        when(organizationLegalChangeRequestRepository.findById(requestId))
                .thenReturn(Optional.of(changeRequest));
        when(organizationLegalChangeMapper.apply(any(), any())).thenReturn(false);
        when(organizationProfileRepository.existsByTaxCodeAndAccountIdNot(TAX_CODE, orgId))
                .thenReturn(true);

        assertThatThrownBy(() -> service.approveLegalChange(moderator(), requestId))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ORGANIZATION_TAX_CODE_TAKEN);

        verify(organizationProfileRepository, never()).save(any());
        verify(queueService).requireNotClaimedByOther(eq(QueueType.LEGAL_CHANGE),
                eq(requestId.toString()), any());
    }

    @Test
    void approveLegalChange_throwsNotFound_whenRequestMissing() {
        UUID requestId = UUID.randomUUID();
        when(organizationLegalChangeRequestRepository.findById(requestId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.approveLegalChange(moderator(), requestId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy yêu cầu đổi thông tin.");

        verifyNoInteractions(organizationLegalChangeMapper);
        verifyNoInteractions(queueService);
    }

    @ParameterizedTest
    @EnumSource(value = LegalChangeRequestStatus.class, names = {"APPROVED", "REJECTED"})
    void approveLegalChange_throwsConflict_whenAlreadyReviewed(LegalChangeRequestStatus status) {
        UUID requestId = UUID.randomUUID();
        OrganizationLegalChangeRequest changeRequest =
                pendingChangeRequest(requestId, baseProfile(UUID.randomUUID()).build());
        changeRequest.setStatus(status);
        when(organizationLegalChangeRequestRepository.findById(requestId))
                .thenReturn(Optional.of(changeRequest));

        // Bấm duyệt lần nữa sẽ áp proposedChanges lên hồ sơ đã đổi tiếp bằng yêu cầu khác
        assertThatThrownBy(() -> service.approveLegalChange(moderator(), requestId))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("ALREADY_REVIEWED");

        verifyNoInteractions(organizationLegalChangeMapper);
        verify(organizationProfileRepository, never()).save(any());
        verifyNoInteractions(queueService);
    }

    @Test
    void approveLegalChange_doesNotTouchProfile_whenProposedChangesAreInvalid() {
        UUID requestId = UUID.randomUUID();
        OrganizationProfile profile = baseProfile(UUID.randomUUID()).build();
        OrganizationLegalChangeRequest changeRequest = pendingChangeRequest(requestId, profile);
        when(organizationLegalChangeRequestRepository.findById(requestId))
                .thenReturn(Optional.of(changeRequest));
        when(organizationLegalChangeMapper.apply(any(), any()))
                .thenThrow(new BadRequestException("proposedChanges có trường không được phép đổi: logoUrl"));

        assertThatThrownBy(() -> service.approveLegalChange(moderator(), requestId))
                .isInstanceOf(BadRequestException.class);

        assertThat(changeRequest.getStatus()).isEqualTo(LegalChangeRequestStatus.PENDING);
        verify(organizationProfileRepository, never()).save(any());
        verify(organizationLegalChangeRequestRepository, never()).save(any());
        verify(queueService).requireNotClaimedByOther(eq(QueueType.LEGAL_CHANGE),
                eq(requestId.toString()), any());
    }

    @Test
    void rejectLegalChange_storesReasonAndLeavesProfileUntouched() {
        UUID requestId = UUID.randomUUID();
        Account moderator = moderator();
        OrganizationProfile profile = baseProfile(UUID.randomUUID()).legalName("Hội Chia Sẻ").build();
        OrganizationLegalChangeRequest changeRequest = pendingChangeRequest(requestId, profile);
        when(organizationLegalChangeRequestRepository.findById(requestId))
                .thenReturn(Optional.of(changeRequest));

        Instant before = Instant.now();
        LegalChangeRequestResponse res = service.rejectLegalChange(moderator, requestId,
                new RejectLegalChangeRequest("Tên mới chưa khớp giấy phép đính kèm"));

        assertThat(res.getId()).isEqualTo(requestId.toString());
        assertThat(res.getStatus()).isEqualTo("REJECTED");
        assertThat(changeRequest.getStatus()).isEqualTo(LegalChangeRequestStatus.REJECTED);
        assertThat(changeRequest.getRejectReason()).isEqualTo("Tên mới chưa khớp giấy phép đính kèm");
        assertThat(changeRequest.getReviewedBy()).isSameAs(moderator);
        assertThat(changeRequest.getReviewedAt()).isAfterOrEqualTo(before);

        // Hồ sơ giữ nguyên thông tin pháp lý cũ đã được xác minh
        assertThat(profile.getLegalName()).isEqualTo("Hội Chia Sẻ");
        verifyNoInteractions(organizationLegalChangeMapper);
        verify(organizationProfileRepository, never()).save(any());

        verify(organizationLegalChangeRequestRepository).save(changeRequest);
        verify(queueService).dequeue(QueueType.LEGAL_CHANGE, requestId.toString());
        verify(notificationService).notify(
                isNull(), eq(NotificationType.VERIFICATION_RESULT), any(), any(),
                eq(NotificationTargetType.LEGAL_CHANGE), eq(requestId), isNull());
    }

    @Test
    void rejectLegalChange_throwsBadRequest_whenReasonMissing() {
        UUID requestId = UUID.randomUUID();

        for (RejectLegalChangeRequest request : List.of(
                new RejectLegalChangeRequest(null),
                new RejectLegalChangeRequest("   "))) {
            assertThatThrownBy(() -> service.rejectLegalChange(moderator(), requestId, request))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessage("reason là bắt buộc khi từ chối.");
        }

        verifyNoInteractions(organizationLegalChangeRequestRepository);
        verifyNoInteractions(queueService);
    }

    @Test
    void rejectLegalChange_throwsBadRequest_whenBodyMissing() {
        // @RequestBody(required = false): body rỗng phải ra đúng 400 của spec
        assertThatThrownBy(() -> service.rejectLegalChange(moderator(), UUID.randomUUID(), null))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("reason là bắt buộc khi từ chối.");
    }

    @Test
    void rejectLegalChange_throwsNotFound_whenRequestMissing() {
        UUID requestId = UUID.randomUUID();
        when(organizationLegalChangeRequestRepository.findById(requestId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.rejectLegalChange(moderator(), requestId,
                new RejectLegalChangeRequest("Giấy phép mờ")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy yêu cầu đổi thông tin.");

        verifyNoInteractions(queueService);
    }

    @Test
    void rejectLegalChange_throwsConflict_whenAlreadyReviewed() {
        UUID requestId = UUID.randomUUID();
        OrganizationLegalChangeRequest changeRequest =
                pendingChangeRequest(requestId, baseProfile(UUID.randomUUID()).build());
        changeRequest.setStatus(LegalChangeRequestStatus.APPROVED);
        when(organizationLegalChangeRequestRepository.findById(requestId))
                .thenReturn(Optional.of(changeRequest));

        assertThatThrownBy(() -> service.rejectLegalChange(moderator(), requestId,
                new RejectLegalChangeRequest("Giấy phép mờ")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("ALREADY_REVIEWED");

        verify(organizationLegalChangeRequestRepository, never()).save(any());
        verifyNoInteractions(queueService);
    }
}
