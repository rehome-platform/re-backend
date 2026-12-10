package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.dto.request.CounterHandoverRequest;
import com.rehome.rehome.dto.request.CounterLookupRequest;
import com.rehome.rehome.dto.response.MemberLookupItemResponse;
import com.rehome.rehome.dto.response.MemberTasksResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.auth.MemberProfile;
import com.rehome.rehome.entity.counter.CounterIdentityConfirmation;
import com.rehome.rehome.entity.enums.AccountStatus;
import com.rehome.rehome.entity.enums.ConsignmentFormStatus;
import com.rehome.rehome.entity.enums.DegradedItemChoice;
import com.rehome.rehome.entity.enums.EndOfTermChoice;
import com.rehome.rehome.entity.enums.InvalidReturnChoice;
import com.rehome.rehome.entity.enums.ItemWithdrawalStatus;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.enums.QueueType;
import com.rehome.rehome.entity.enums.ReturnRequestStatus;
import com.rehome.rehome.entity.enums.ReturnedItemAction;
import com.rehome.rehome.entity.marketplace.ConsignmentForm;
import com.rehome.rehome.entity.marketplace.DegradedItemCase;
import com.rehome.rehome.entity.marketplace.EndOfTermDecision;
import com.rehome.rehome.entity.marketplace.ItemWithdrawalRequest;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.ReturnRequest;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.AuditLogRepository;
import com.rehome.rehome.repository.ConsignmentFormRepository;
import com.rehome.rehome.repository.CounterIdentityConfirmationRepository;
import com.rehome.rehome.repository.DegradedItemCaseRepository;
import com.rehome.rehome.repository.EndOfTermDecisionRepository;
import com.rehome.rehome.repository.ItemWithdrawalRequestRepository;
import com.rehome.rehome.repository.MemberProfileRepository;
import com.rehome.rehome.repository.OrderItemRepository;
import com.rehome.rehome.repository.ReturnRequestRepository;
import com.rehome.rehome.service.QueueService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CounterServiceImplTest {
    @Test void getTasks_restoresAuthoritativeIdentityAfterRefresh() {
        when(memberProfileRepository.existsById(memberId)).thenReturn(true);
        var identity = CounterIdentityConfirmation.builder().accountId(memberId).confirmedBy(moderator)
                .confirmedAt(Instant.now().minusSeconds(30)).expiresAt(Instant.now().plusSeconds(600)).build();
        when(identityConfirmationRepository.findById(memberId)).thenReturn(Optional.of(identity));
        var tasks = service.getTasks(moderatorWithWarehouse, memberId);
        assertThat(tasks.isIdentityConfirmed()).isTrue();
        assertThat(tasks.getIdentityExpiresAt()).isEqualTo(identity.getExpiresAt());
        assertThat(tasks.getIdentityConfirmedBy()).isEqualTo(moderator.getId());
        identity.setExpiresAt(Instant.now().minusSeconds(1));
        assertThat(service.getTasks(moderatorWithWarehouse, memberId).isIdentityConfirmed()).isFalse();
    }


    @Mock private MemberProfileRepository memberProfileRepository;
    @Mock private ConsignmentFormRepository consignmentFormRepository;
    @Mock private com.rehome.rehome.repository.ConsignmentReceiptRepository consignmentReceiptRepository;
    @Mock private com.rehome.rehome.repository.ProductRepository productRepository;
    @Mock private AccountRepository accountRepository;
    @Mock private CounterIdentityConfirmationRepository identityConfirmationRepository;
    @Mock private ItemWithdrawalRequestRepository itemWithdrawalRequestRepository;
    @Mock private EndOfTermDecisionRepository endOfTermDecisionRepository;
    @Mock private ReturnRequestRepository returnRequestRepository;
    @Mock private DegradedItemCaseRepository degradedItemCaseRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private QueueService queueService;

    @Mock private com.rehome.rehome.component.AuditLogger auditLogger;
    @InjectMocks private CounterServiceImpl service;

    private final UUID moderatorId = UUID.randomUUID();
    private final UUID memberId = UUID.randomUUID();
    private final UUID refId = UUID.randomUUID();

    private Account moderator;
    private Account moderatorWithWarehouse;
    private final UUID warehouseId = UUID.randomUUID();
    private Account member;
    private CounterIdentityConfirmation validConfirmation;

    @BeforeEach
    void setUp() {
        moderator = Account.builder().id(moderatorId).role(com.rehome.rehome.entity.enums.Role.MODERATOR)
                .warehouse(Warehouse.builder().id(warehouseId).name("Kho Quận 7").build()).build();
        moderatorWithWarehouse = Account.builder().id(moderatorId).role(com.rehome.rehome.entity.enums.Role.MODERATOR)
                .warehouse(Warehouse.builder().id(warehouseId).build()).build();
        member = Account.builder().id(memberId).build();

        validConfirmation = CounterIdentityConfirmation.builder()
                .accountId(memberId)
                .confirmedAt(Instant.now())
                .expiresAt(Instant.now().plus(10, ChronoUnit.MINUTES))
                .confirmedBy(moderator)
                .build();


    // Mặc định: danh tính đã được xác nhận và còn hạn. Từng test bàn giao sẽ ghi đè khi cần.
        lenient().when(identityConfirmationRepository.findById(memberId)).thenReturn(Optional.of(validConfirmation));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "ITEM_WITHDRAWAL", "END_OF_TERM_TAKE_BACK", "INVALID_RETURN_PICKUP", "DEGRADED_ITEM_PICKUP"})
    void handoverFromAnotherWarehouseDoesNotChangeRecordsOrDequeue(String context) {
        var foreign = Warehouse.builder().id(UUID.randomUUID()).build();
        switch (context) {
            case "ITEM_WITHDRAWAL" -> {
                var item = itemWithdrawalRequest(member, ItemWithdrawalStatus.PENDING_PICKUP);
                item.getProduct().setWarehouse(foreign);
                when(itemWithdrawalRequestRepository.findById(refId)).thenReturn(Optional.of(item));
            }
            case "END_OF_TERM_TAKE_BACK" -> {
                var item = endOfTermDecision(member, EndOfTermChoice.TAKE_BACK, null);
                item.getProduct().setWarehouse(foreign);
                when(endOfTermDecisionRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(item));
                when(productRepository.findByIdForUpdate(item.getProduct().getId()))
                        .thenReturn(Optional.of(item.getProduct()));
            }
            case "INVALID_RETURN_PICKUP" -> {
                var item = returnRequest(member, ReturnRequestStatus.INVALID, InvalidReturnChoice.WAREHOUSE_PICKUP, null);
                item.getOrder().setWarehouse(foreign);
                when(returnRequestRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(item));
            }
            case "DEGRADED_ITEM_PICKUP" -> {
                var item = degradedItemCase(member, DegradedItemChoice.PARTIAL_WITH_ITEM_BACK, null);
                item.getProduct().setWarehouse(foreign);
                when(degradedItemCaseRepository.findById(refId)).thenReturn(Optional.of(item));
            }
            default -> throw new AssertionError(context);
        }
        assertThatThrownBy(() -> service.handover(moderator, request(context, memberId, refId.toString())))
                .isInstanceOf(com.rehome.rehome.exception.ForbiddenException.class);
        verify(itemWithdrawalRequestRepository, never()).save(any());
        verify(endOfTermDecisionRepository, never()).save(any());
        verify(returnRequestRepository, never()).save(any());
        verify(degradedItemCaseRepository, never()).save(any());
        verify(productRepository, never()).save(any());
        verifyNoInteractions(queueService, auditLogger);
    }

    private CounterHandoverRequest request(String context, UUID accountId, String refId) {
        CounterHandoverRequest r = new CounterHandoverRequest();
        r.setContext(context);
        r.setAccountId(accountId);
        r.setRefId(refId);
        return r;
    }

    private CounterLookupRequest lookupRequest(String memberCode, String phone, String qrPayload) {
        CounterLookupRequest r = new CounterLookupRequest();
        r.setMemberCode(memberCode);
        r.setPhone(phone);
        r.setQrPayload(qrPayload);
        return r;
    }

    private MemberProfile profile(UUID accountId, String memberCode) {
        Account account = Account.builder()
                .id(accountId)
                .email("anh.ta@example.com")
                .phone("0912345678")
                .createdAt(Instant.parse("2026-01-15T03:00:00Z"))
                .build();
        return MemberProfile.builder()
                .accountId(accountId)
                .account(account)
                .fullName("Tạ Thị Ngọc Anh")
                .avatarUrl("https://cdn.rehome.vn/uploads/avatar.jpg")
                .memberCode(memberCode)
                .build();
    }

    private void assertErrorCode(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(expected);
    }

    private void verifyNoRecordRepoTouched() {
        verifyNoInteractions(itemWithdrawalRequestRepository);
        verifyNoInteractions(endOfTermDecisionRepository);
        verifyNoInteractions(returnRequestRepository);
        verifyNoInteractions(degradedItemCaseRepository);
    }

    // ---------------------------------------------------------------- lookup (API 25)

    @Test
    @DisplayName("lookup: tra theo phone -> trả về danh sách có Member")
    void lookup_byPhone_found() {
        when(memberProfileRepository.findByAccount_Phone("0912345678"))
                .thenReturn(List.of(profile(memberId, "MB-000123")));

        List<MemberLookupItemResponse> result = service.lookup(moderatorWithWarehouse, lookupRequest(null, "0912345678", null));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getAccountId()).isEqualTo(memberId);
        assertThat(result.get(0).getFullName()).isEqualTo("Tạ Thị Ngọc Anh");
        assertThat(result.get(0).getAvatarUrl()).isEqualTo("https://cdn.rehome.vn/uploads/avatar.jpg");
        assertThat(result.get(0).getMemberCode()).isEqualTo("MB-000123");
    }

    @Test
    @DisplayName("lookup: tra theo memberCode -> đúng 1 phần tử")
    void lookup_byMemberCode_found() {
        when(memberProfileRepository.findByMemberCode("MB-000123"))
                .thenReturn(Optional.of(profile(memberId, "MB-000123")));

        List<MemberLookupItemResponse> result = service.lookup(moderatorWithWarehouse, lookupRequest("MB-000123", null, null));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getMemberCode()).isEqualTo("MB-000123");
    }

    @Test
    @DisplayName("lookup: tra theo qrPayload -> coi payload là memberCode")
    void lookup_byQrPayload_usesMemberCodeLookup() {
        when(memberProfileRepository.findByMemberCode("MB-000123"))
                .thenReturn(Optional.of(profile(memberId, "MB-000123")));

        List<MemberLookupItemResponse> result = service.lookup(moderatorWithWarehouse, lookupRequest(null, null, "MB-000123"));

        assertThat(result).hasSize(1);
        verify(memberProfileRepository).findByMemberCode("MB-000123");
    }

    @Test
    @DisplayName("lookup: Moderator chưa gán kho -> MODERATOR_NO_WAREHOUSE, không truy vấn Member")
    void lookup_moderatorWithoutWarehouse_throws() {
        assertErrorCode(() -> service.lookup(Account.builder().id(moderatorId).build(), lookupRequest("MB-000123", null, null)),
                ErrorCode.MODERATOR_NO_WAREHOUSE);

        verifyNoInteractions(memberProfileRepository);
    }

    @Test
    @DisplayName("lookup: trả email (không mask), phone, joinedAt từ Account")
    void lookup_returnsContactInfo() {
        when(memberProfileRepository.findByMemberCode("MB-000123"))
                .thenReturn(Optional.of(profile(memberId, "MB-000123")));

        MemberLookupItemResponse r = service.lookup(moderatorWithWarehouse, lookupRequest("MB-000123", null, null)).get(0);

        assertThat(r.getEmail()).isEqualTo("anh.ta@example.com");
        assertThat(r.getPhone()).isEqualTo("0912345678");
        assertThat(r.getJoinedAt()).isEqualTo(Instant.parse("2026-01-15T03:00:00Z"));
    }

    @Test
    @DisplayName("lookup: lastWarehouseVisit lấy từ CounterIdentityConfirmation; chưa từng đến quầy thì null")
    void lookup_lastWarehouseVisit() {
        when(memberProfileRepository.findByMemberCode("MB-000123"))
                .thenReturn(Optional.of(profile(memberId, "MB-000123")));
        Instant confirmedAt = Instant.parse("2026-11-03T09:30:00Z");
        when(identityConfirmationRepository.findAllById(List.of(memberId)))
                .thenReturn(List.of(CounterIdentityConfirmation.builder()
                        .accountId(memberId).confirmedAt(confirmedAt)
                        .expiresAt(confirmedAt.plus(15, ChronoUnit.MINUTES)).confirmedBy(moderator).build()));

        MemberLookupItemResponse withVisit = service.lookup(moderatorWithWarehouse,
                lookupRequest("MB-000123", null, null)).get(0);
        assertThat(withVisit.getLastWarehouseVisit()).isEqualTo(confirmedAt);

        when(identityConfirmationRepository.findAllById(List.of(memberId))).thenReturn(List.of());
        MemberLookupItemResponse neverVisited = service.lookup(moderatorWithWarehouse,
                lookupRequest("MB-000123", null, null)).get(0);
        assertThat(neverVisited.getLastWarehouseVisit()).isNull();
    }

    @Test
    @DisplayName("lookup: violationSummary đếm audit log BAN_ACCOUNT, kèm trạng thái khoá hiện tại")
    void lookup_violationSummary_fromAuditLog() {
        MemberProfile banned = profile(memberId, "MB-000123");
        banned.getAccount().setStatus(AccountStatus.BANNED);
        banned.getAccount().setBanReason("Bán hàng giả");
        when(memberProfileRepository.findByMemberCode("MB-000123")).thenReturn(Optional.of(banned));
        Instant lastBan = Instant.parse("2026-10-20T01:00:00Z");
        when(auditLogRepository.summarizeByTarget(eq("BAN_ACCOUNT"), eq("ACCOUNT"), any()))
                .thenReturn(List.<Object[]>of(new Object[]{memberId.toString(), 3L, lastBan}));

        MemberLookupItemResponse.ViolationSummary v = service.lookup(moderatorWithWarehouse,
                lookupRequest("MB-000123", null, null)).get(0).getViolationSummary();

        assertThat(v.getTotalViolations()).isEqualTo(3);
        assertThat(v.getIsCurrentlyBanned()).isTrue();
        assertThat(v.getBanReason()).isEqualTo("Bán hàng giả");
        assertThat(v.getLastViolationAt()).isEqualTo(lastBan);
    }

    @Test
    @DisplayName("lookup: chưa từng bị khoá -> totalViolations = 0, không banReason, lastViolationAt null")
    void lookup_violationSummary_clean() {
        MemberProfile clean = profile(memberId, "MB-000123");
        clean.getAccount().setStatus(AccountStatus.ACTIVE);
        clean.getAccount().setBanReason("lý do cũ không được lộ khi không bị khoá");
        when(memberProfileRepository.findByMemberCode("MB-000123")).thenReturn(Optional.of(clean));

        MemberLookupItemResponse.ViolationSummary v = service.lookup(moderatorWithWarehouse,
                lookupRequest("MB-000123", null, null)).get(0).getViolationSummary();

        assertThat(v.getTotalViolations()).isZero();
        assertThat(v.getIsCurrentlyBanned()).isFalse();
        assertThat(v.getBanReason()).isNull();
        assertThat(v.getLastViolationAt()).isNull();
    }

    @Test
    @DisplayName("lookup: activeConsignments chỉ nạp form PENDING/APPROVED/INSPECTING trong kho của Moderator")
    void lookup_activeConsignments_scopedToModeratorWarehouse() {
        when(memberProfileRepository.findByMemberCode("MB-000123"))
                .thenReturn(Optional.of(profile(memberId, "MB-000123")));
        ConsignmentForm form = ConsignmentForm.builder()
                .id(UUID.randomUUID()).member(member).formNo("KG-000123").productName("Áo khoác len")
                .desiredPrice(new BigDecimal("250000")).status(ConsignmentFormStatus.APPROVED)
                .createdAt(Instant.parse("2026-11-01T00:00:00Z")).build();
        when(consignmentFormRepository.findByMember_IdInAndWarehouse_IdAndStatusInOrderByCreatedAtAsc(
                eq(List.of(memberId)), eq(warehouseId),
                eq(List.of(ConsignmentFormStatus.PENDING, ConsignmentFormStatus.APPROVED,
                        ConsignmentFormStatus.INSPECTING))))
                .thenReturn(List.of(form));

        List<MemberLookupItemResponse.ActiveConsignmentItem> items = service.lookup(moderatorWithWarehouse,
                lookupRequest("MB-000123", null, null)).get(0).getActiveConsignments();

        assertThat(items).hasSize(1);
        assertThat(items.get(0).getFormNo()).isEqualTo("KG-000123");
        assertThat(items.get(0).getProductName()).isEqualTo("Áo khoác len");
        assertThat(items.get(0).getStatus()).isEqualTo(ConsignmentFormStatus.APPROVED);
    }

    @Test
    @DisplayName("lookup: chỉ đếm món còn ON_SALE, RESERVED hoặc WAREHOUSE")
    void lookup_activeConsignments_excludesInactiveProducts() {
        when(memberProfileRepository.findByMemberCode("MB-000123"))
                .thenReturn(Optional.of(profile(memberId, "MB-000123")));
        List<ProductStatus> statuses = List.of(ProductStatus.ON_SALE, ProductStatus.RESERVED,
                ProductStatus.WAREHOUSE, ProductStatus.SOLD, ProductStatus.WITHDRAWN,
                ProductStatus.UNCLAIMED, ProductStatus.DONATED);
        List<ConsignmentForm> forms = new java.util.ArrayList<>();
        List<com.rehome.rehome.repository.ProductRepository.FormProductStatus> productStatuses = new java.util.ArrayList<>();
        for (int i = 0; i < statuses.size(); i++) {
            ConsignmentForm form = ConsignmentForm.builder().id(UUID.randomUUID()).member(member)
                    .formNo("KG-" + i).productName("Item " + i).status(ConsignmentFormStatus.INSPECTING).build();
            forms.add(form);
            var productStatus = org.mockito.Mockito.mock(
                    com.rehome.rehome.repository.ProductRepository.FormProductStatus.class);
            when(productStatus.getFormId()).thenReturn(form.getId());
            when(productStatus.getProductStatus()).thenReturn(statuses.get(i));
            productStatuses.add(productStatus);
        }
        when(consignmentFormRepository.findByMember_IdInAndWarehouse_IdAndStatusInOrderByCreatedAtAsc(
                eq(List.of(memberId)), eq(warehouseId), any())).thenReturn(forms);
        when(productRepository.findStatusesByFormIds(any())).thenReturn(productStatuses);

        List<MemberLookupItemResponse.ActiveConsignmentItem> items = service.lookup(moderatorWithWarehouse,
                lookupRequest("MB-000123", null, null)).get(0).getActiveConsignments();

        assertThat(items).extracting(MemberLookupItemResponse.ActiveConsignmentItem::getProductName)
                .containsExactly("Item 0", "Item 1", "Item 2");
    }

    @Test
    @DisplayName("lookup: input được trim trước khi tra")
    void lookup_inputIsTrimmed() {
        when(memberProfileRepository.findByAccount_Phone("0912345678"))
                .thenReturn(List.of(profile(memberId, "MB-000123")));

        service.lookup(moderatorWithWarehouse, lookupRequest(null, "  0912345678  ", null));

        verify(memberProfileRepository).findByAccount_Phone("0912345678");
    }

    @Test
    @DisplayName("lookup: không gửi field nào -> LOOKUP_INVALID_INPUT")
    void lookup_noneProvided_throws() {
        assertErrorCode(() -> service.lookup(moderatorWithWarehouse, lookupRequest(null, null, null)), ErrorCode.LOOKUP_INVALID_INPUT);

        verifyNoInteractions(memberProfileRepository);
    }

    @Test
    @DisplayName("lookup: field rỗng hoặc toàn khoảng trắng coi như không gửi -> LOOKUP_INVALID_INPUT")
    void lookup_blankFields_throws() {
        assertErrorCode(() -> service.lookup(moderatorWithWarehouse, lookupRequest("", "   ", null)), ErrorCode.LOOKUP_INVALID_INPUT);

        verifyNoInteractions(memberProfileRepository);
    }

    @Test
    @DisplayName("lookup: gửi 2 field -> LOOKUP_INVALID_INPUT")
    void lookup_twoProvided_throws() {
        assertErrorCode(() -> service.lookup(moderatorWithWarehouse, lookupRequest("MB-000123", "0912345678", null)),
                ErrorCode.LOOKUP_INVALID_INPUT);

        verifyNoInteractions(memberProfileRepository);
    }

    @Test
    @DisplayName("lookup: gửi đủ 3 field -> LOOKUP_INVALID_INPUT")
    void lookup_threeProvided_throws() {
        assertErrorCode(() -> service.lookup(moderatorWithWarehouse, lookupRequest("MB-000123", "0912345678", "MB-000123")),
                ErrorCode.LOOKUP_INVALID_INPUT);

        verifyNoInteractions(memberProfileRepository);
    }

    @Test
    @DisplayName("lookup: phone không có Member -> MEMBER_NOT_FOUND")
    void lookup_phoneNotFound_throws() {
        when(memberProfileRepository.findByAccount_Phone("0900000000")).thenReturn(List.of());

        assertErrorCode(() -> service.lookup(moderatorWithWarehouse, lookupRequest(null, "0900000000", null)), ErrorCode.MEMBER_NOT_FOUND);
    }

    @Test
    @DisplayName("lookup: memberCode không tồn tại -> MEMBER_NOT_FOUND")
    void lookup_memberCodeNotFound_throws() {
        when(memberProfileRepository.findByMemberCode("MB-999999")).thenReturn(Optional.empty());

        assertErrorCode(() -> service.lookup(moderatorWithWarehouse, lookupRequest("MB-999999", null, null)), ErrorCode.MEMBER_NOT_FOUND);
    }

    // ---------------------------------------------------------------- getTasks (API 27)

    @Test
    @DisplayName("getTasks: Member không tồn tại -> MEMBER_NOT_FOUND, không query các bảng việc")
    void getTasks_memberNotFound_throws() {
        when(memberProfileRepository.existsById(memberId)).thenReturn(false);

        assertErrorCode(() -> service.getTasks(moderatorWithWarehouse, memberId), ErrorCode.MEMBER_NOT_FOUND);

        verifyNoInteractions(consignmentFormRepository);
        verifyNoRecordRepoTouched();
    }

    @Test
    @DisplayName("getTasks: cả năm nhóm việc đều được truy vấn theo kho của Moderator")
    void getTasks_scopesAllFiveGroupsToModeratorWarehouse() {
        UUID hcmWarehouseId = UUID.randomUUID();
        UUID hnWarehouseId = UUID.randomUUID();
        Account hcmModerator = Account.builder().id(UUID.randomUUID())
                .warehouse(Warehouse.builder().id(hcmWarehouseId).build()).build();
        Account hnModerator = Account.builder().id(UUID.randomUUID())
                .warehouse(Warehouse.builder().id(hnWarehouseId).build()).build();
        when(memberProfileRepository.existsById(memberId)).thenReturn(true);

        service.getTasks(hcmModerator, memberId);
        service.getTasks(hnModerator, memberId);

        verify(consignmentFormRepository).findByMember_IdAndWarehouse_IdAndStatusInOrderByCreatedAtAsc(
                eq(memberId), eq(hcmWarehouseId), any());
        verify(consignmentFormRepository).findByMember_IdAndWarehouse_IdAndStatusInOrderByCreatedAtAsc(
                eq(memberId), eq(hnWarehouseId), any());
        verify(itemWithdrawalRequestRepository).findByMember_IdAndProduct_Warehouse_IdAndStatusOrderByCreatedAtAsc(
                memberId, hcmWarehouseId, ItemWithdrawalStatus.PENDING_PICKUP);
        verify(itemWithdrawalRequestRepository).findByMember_IdAndProduct_Warehouse_IdAndStatusOrderByCreatedAtAsc(
                memberId, hnWarehouseId, ItemWithdrawalStatus.PENDING_PICKUP);
        verify(endOfTermDecisionRepository).findPendingTakeBackByMemberIdAndWarehouseId(memberId, hcmWarehouseId);
        verify(endOfTermDecisionRepository).findPendingTakeBackByMemberIdAndWarehouseId(memberId, hnWarehouseId);
        verify(degradedItemCaseRepository).findPendingPickupByMemberIdAndWarehouseId(memberId, hcmWarehouseId);
        verify(degradedItemCaseRepository).findPendingPickupByMemberIdAndWarehouseId(memberId, hnWarehouseId);
        verify(returnRequestRepository).findRecentInvalidByBuyerIdAndWarehouseId(eq(memberId), eq(hcmWarehouseId), any());
        verify(returnRequestRepository).findRecentInvalidByBuyerIdAndWarehouseId(eq(memberId), eq(hnWarehouseId), any());
    }

    @Test
    @DisplayName("getTasks: TAKE_BACK chỉ hiện khi sản phẩm vẫn đang WITHDRAWN")
    void getTasks_hidesEndOfTermItemsNoLongerWithdrawn() {
        EndOfTermDecision unclaimed = endOfTermDecision(member, EndOfTermChoice.TAKE_BACK, null);
        unclaimed.setId(UUID.randomUUID());
        unclaimed.getProduct().setStatus(ProductStatus.UNCLAIMED);
        EndOfTermDecision donated = endOfTermDecision(member, EndOfTermChoice.TAKE_BACK, null);
        donated.setId(UUID.randomUUID());
        donated.getProduct().setStatus(ProductStatus.DONATED);
        EndOfTermDecision withdrawn = endOfTermDecision(member, EndOfTermChoice.TAKE_BACK, null);
        withdrawn.setId(UUID.randomUUID());
        withdrawn.getProduct().setStatus(ProductStatus.WITHDRAWN);
        when(memberProfileRepository.existsById(memberId)).thenReturn(true);
        when(endOfTermDecisionRepository.findPendingTakeBackByMemberIdAndWarehouseId(memberId, warehouseId))
                .thenReturn(List.of(unclaimed, donated, withdrawn));

        MemberTasksResponse result = service.getTasks(moderatorWithWarehouse, memberId);

        assertThat(result.getPendingEndOfTerm()).extracting(MemberTasksResponse.PendingEndOfTermItem::getId)
                .containsExactly(withdrawn.getId());
    }

    @Test
    @DisplayName("getTasks: chưa có việc nào -> 5 mảng rỗng, form được lấy với PENDING và APPROVED")
    void getTasks_noTasks_returnsEmptyLists() {
        List<ConsignmentFormStatus> openStatuses =
                List.of(ConsignmentFormStatus.PENDING, ConsignmentFormStatus.APPROVED, ConsignmentFormStatus.INSPECTING);
        when(memberProfileRepository.existsById(memberId)).thenReturn(true);
        when(consignmentFormRepository.findByMember_IdAndWarehouse_IdAndStatusInOrderByCreatedAtAsc(eq(memberId), eq(warehouseId), eq(openStatuses)))
                .thenReturn(List.of());
        when(itemWithdrawalRequestRepository.findByMember_IdAndProduct_Warehouse_IdAndStatusOrderByCreatedAtAsc(
                memberId, warehouseId, ItemWithdrawalStatus.PENDING_PICKUP)).thenReturn(List.of());
        when(endOfTermDecisionRepository.findPendingTakeBackByMemberIdAndWarehouseId(memberId, warehouseId)).thenReturn(List.of());
        when(degradedItemCaseRepository.findPendingPickupByMemberIdAndWarehouseId(memberId, warehouseId)).thenReturn(List.of());
        when(returnRequestRepository.findRecentInvalidByBuyerIdAndWarehouseId(eq(memberId), eq(warehouseId), any())).thenReturn(List.of());

        MemberTasksResponse result = service.getTasks(moderatorWithWarehouse, memberId);

        assertThat(result.getPendingForms()).isEmpty();
        assertThat(result.getPendingWithdrawals()).isEmpty();
        assertThat(result.getPendingEndOfTerm()).isEmpty();
        assertThat(result.getPendingDegradedItems()).isEmpty();
        assertThat(result.getPendingInvalidReturns()).isEmpty();
        verifyNoInteractions(orderItemRepository);
    }

    @Test
    void getTasks_returnsConfirmedReceiptAndOriginalProductForInspectingForm() {
        UUID memberId = UUID.randomUUID();
        ConsignmentForm form = ConsignmentForm.builder().id(UUID.randomUUID())
                .status(ConsignmentFormStatus.INSPECTING).build();
        var receipt = com.rehome.rehome.entity.marketplace.ConsignmentReceipt.builder()
                .id(UUID.randomUUID()).consignmentForm(form).confirmedAt(Instant.now()).build();
        Product product = Product.builder().id("SKU-ORIGINAL").status(ProductStatus.ON_SALE).build();
        var link = org.mockito.Mockito.mock(com.rehome.rehome.repository.ProductRepository.FormProductId.class);
        when(link.getFormId()).thenReturn(form.getId());
        when(link.getProductId()).thenReturn(product.getId());
        when(memberProfileRepository.existsById(memberId)).thenReturn(true);
        when(consignmentFormRepository.findByMember_IdAndWarehouse_IdAndStatusInOrderByCreatedAtAsc(eq(memberId), eq(warehouseId), any()))
                .thenReturn(List.of(form));
        when(consignmentReceiptRepository.findLatestByFormIds(List.of(form.getId()))).thenReturn(List.of(receipt));
        when(productRepository.findProductIdsByFormIds(List.of(form.getId()))).thenReturn(List.of(link));
        when(productRepository.findAllById(any())).thenReturn(List.of(product));

        var task = service.getTasks(moderatorWithWarehouse, memberId).getPendingForms().get(0);
        assertThat(task.getReceiptId()).isEqualTo(receipt.getId());
        assertThat(task.getConfirmedAt()).isEqualTo(receipt.getConfirmedAt());
        assertThat(task.getProductSku()).isEqualTo("SKU-ORIGINAL");
        assertThat(task.getProductStatus()).isEqualTo(ProductStatus.ON_SALE);
        assertThat(task.getActiveWithdrawalId()).isNull();
        assertThat(task.getActiveWithdrawalStatus()).isNull();
        assertThat(task.getDisplayStatus()).isEqualTo("ON_SALE");
        assertThat(task.getResumeStep()).isEqualTo(com.rehome.rehome.entity.enums.ModeratorResumeStep.COMPLETED);
        verify(consignmentFormRepository).findByMember_IdAndWarehouse_IdAndStatusInOrderByCreatedAtAsc(memberId, warehouseId,
                List.of(ConsignmentFormStatus.PENDING, ConsignmentFormStatus.APPROVED, ConsignmentFormStatus.INSPECTING));

        when(productRepository.findProductIdsByFormIds(List.of(form.getId()))).thenReturn(List.of());
        task = service.getTasks(moderatorWithWarehouse, memberId).getPendingForms().get(0);
        assertThat(task.getProductSku()).isNull();
        assertThat(task.getResumeStep()).isEqualTo(com.rehome.rehome.entity.enums.ModeratorResumeStep.STOCK_IN);
        receipt.setConfirmedAt(null);
        task = service.getTasks(moderatorWithWarehouse, memberId).getPendingForms().get(0);
        assertThat(task.getResumeStep()).isEqualTo(com.rehome.rehome.entity.enums.ModeratorResumeStep.AWAIT_MEMBER_CONFIRM);
        when(consignmentReceiptRepository.findLatestByFormIds(List.of(form.getId()))).thenReturn(List.of());
        task = service.getTasks(moderatorWithWarehouse, memberId).getPendingForms().get(0);
        assertThat(task.getReceiptId()).isNull();
        assertThat(task.getResumeStep()).isEqualTo(com.rehome.rehome.entity.enums.ModeratorResumeStep.INSPECTION);
    }

    @Test
    void getTasks_batchesActiveWithdrawalsAndKeepsWarehouseWithoutWithdrawalDistinct() {
        List<Product> products = List.of(
                Product.builder().id("PENDING-APPROVAL").status(ProductStatus.WAREHOUSE).build(),
                Product.builder().id("LEGACY-PICKUP").status(ProductStatus.WITHDRAWN).build(),
                Product.builder().id("ON-SALE").status(ProductStatus.ON_SALE).build(),
                Product.builder().id("END-OF-TERM").status(ProductStatus.WAREHOUSE).build());
        var forms = new java.util.ArrayList<ConsignmentForm>();
        var links = new java.util.ArrayList<com.rehome.rehome.repository.ProductRepository.FormProductId>();
        for (Product product : products) {
            var form = ConsignmentForm.builder().id(UUID.randomUUID()).status(ConsignmentFormStatus.INSPECTING).build();
            forms.add(form);
            var link = org.mockito.Mockito.mock(com.rehome.rehome.repository.ProductRepository.FormProductId.class);
            when(link.getFormId()).thenReturn(form.getId());
            when(link.getProductId()).thenReturn(product.getId());
            links.add(link);
        }
        var approval = ItemWithdrawalRequest.builder().id(UUID.randomUUID()).product(products.get(0))
                .status(ItemWithdrawalStatus.PENDING_APPROVAL).build();
        var pickup = ItemWithdrawalRequest.builder().id(UUID.randomUUID()).product(products.get(1))
                .status(ItemWithdrawalStatus.PENDING_PICKUP).build();
        when(memberProfileRepository.existsById(memberId)).thenReturn(true);
        when(consignmentFormRepository.findByMember_IdAndWarehouse_IdAndStatusInOrderByCreatedAtAsc(eq(memberId), eq(warehouseId), any()))
                .thenReturn(forms);
        when(productRepository.findProductIdsByFormIds(any())).thenReturn(links);
        when(productRepository.findAllById(any())).thenReturn(products);
        when(itemWithdrawalRequestRepository.findByProductIdsAndStatusIn(any(), any()))
                .thenReturn(List.of(approval, pickup));

        var items = service.getTasks(moderatorWithWarehouse, memberId).getPendingForms();

        assertThat(items.get(0).getActiveWithdrawalId()).isEqualTo(approval.getId());
        assertThat(items.get(0).getActiveWithdrawalStatus()).isEqualTo(ItemWithdrawalStatus.PENDING_APPROVAL);
        assertThat(items.get(1).getActiveWithdrawalId()).isEqualTo(pickup.getId());
        assertThat(items.get(1).getActiveWithdrawalStatus()).isEqualTo(ItemWithdrawalStatus.PENDING_PICKUP);
        assertThat(items.get(2).getActiveWithdrawalId()).isNull();
        assertThat(items.get(2).getActiveWithdrawalStatus()).isNull();
        assertThat(items.get(3).getProductStatus()).isEqualTo(ProductStatus.WAREHOUSE);
        assertThat(items.get(3).getActiveWithdrawalId()).isNull();
        assertThat(items.get(3).getActiveWithdrawalStatus()).isNull();
        verify(itemWithdrawalRequestRepository).findByProductIdsAndStatusIn(
                org.mockito.ArgumentMatchers.argThat(ids -> ids.size() == 3
                        && ids.containsAll(List.of("PENDING-APPROVAL", "LEGACY-PICKUP", "END-OF-TERM"))),
                eq(List.of(ItemWithdrawalStatus.PENDING_APPROVAL, ItemWithdrawalStatus.PENDING_PICKUP)));
        verify(itemWithdrawalRequestRepository, never()).findFirstByProduct_IdAndStatusIn(any(), any());
    }

    @Test
    @DisplayName("getTasks: map đúng dữ liệu của cả 5 nhóm việc")
    void getTasks_mapsAllGroups() {
        Instant now = Instant.parse("2026-10-13T08:00:00Z");
        Product product = Product.builder().id("Q7-AK-000845").name("\u00C1o kho\u00E1c denim").member(member)
                .status(ProductStatus.WITHDRAWN).build();

        ConsignmentForm form = ConsignmentForm.builder()
                .id(UUID.randomUUID())
                .productName("Váy hoa")
                .desiredPrice(new BigDecimal("250000"))
                .status(ConsignmentFormStatus.APPROVED)
                .createdAt(now)
                .build();
        ItemWithdrawalRequest withdrawal = ItemWithdrawalRequest.builder()
                .id(UUID.randomUUID())
                .product(product)
                .member(member)
                .feeCharged(new BigDecimal("30000"))
                .pickupDeadline(now.plusSeconds(3600))
                .build();
        EndOfTermDecision decision = EndOfTermDecision.builder()
                .id(UUID.randomUUID())
                .product(product)
                .decision(EndOfTermChoice.TAKE_BACK)
                .deadline(now.plusSeconds(7200))
                .build();
        DegradedItemCase degradedCase = DegradedItemCase.builder()
                .id(UUID.randomUUID())
                .product(product)
                .choice(DegradedItemChoice.PARTIAL_WITH_ITEM_BACK)
                .paidAmount(new BigDecimal("60000"))
                .decidedAt(now.plusSeconds(1800))
                .build();
        Order order = Order.builder().id(UUID.randomUUID()).buyer(member).build();
        ReturnRequest invalidReturn = ReturnRequest.builder()
                .id(UUID.randomUUID())
                .order(order)
                .status(ReturnRequestStatus.INVALID)
                .pickupDeadline(now.plusSeconds(600))
                .createdAt(now)
                .build();
        OrderItem orderItem = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product).build();

        when(memberProfileRepository.existsById(memberId)).thenReturn(true);
        when(consignmentFormRepository.findByMember_IdAndWarehouse_IdAndStatusInOrderByCreatedAtAsc(eq(memberId), eq(warehouseId), any()))
                .thenReturn(List.of(form));
        when(itemWithdrawalRequestRepository.findByMember_IdAndProduct_Warehouse_IdAndStatusOrderByCreatedAtAsc(
                memberId, warehouseId, ItemWithdrawalStatus.PENDING_PICKUP)).thenReturn(List.of(withdrawal));
        when(endOfTermDecisionRepository.findPendingTakeBackByMemberIdAndWarehouseId(memberId, warehouseId)).thenReturn(List.of(decision));
        when(degradedItemCaseRepository.findPendingPickupByMemberIdAndWarehouseId(memberId, warehouseId)).thenReturn(List.of(degradedCase));
        when(returnRequestRepository.findRecentInvalidByBuyerIdAndWarehouseId(eq(memberId), eq(warehouseId), any()))
                .thenReturn(List.of(invalidReturn));
        when(orderItemRepository.findAllByOrder_IdInOrderByIdAsc(List.of(order.getId())))
                .thenReturn(List.of(orderItem));

        MemberTasksResponse result = service.getTasks(moderatorWithWarehouse, memberId);

        assertThat(result.getPendingForms()).hasSize(1);
        MemberTasksResponse.PendingFormItem f = result.getPendingForms().get(0);
        assertThat(f.getId()).isEqualTo(form.getId());
        assertThat(f.getProductName()).isEqualTo("Váy hoa");
        assertThat(f.getDesiredPrice()).isEqualByComparingTo("250000");
        assertThat(f.getStatus()).isEqualTo(ConsignmentFormStatus.APPROVED);
        assertThat(f.getCreatedAt()).isEqualTo(now);

        assertThat(result.getPendingWithdrawals()).hasSize(1);
        MemberTasksResponse.PendingWithdrawalItem w = result.getPendingWithdrawals().get(0);
        assertThat(w.getId()).isEqualTo(withdrawal.getId());
        assertThat(w.getProductId()).isEqualTo("Q7-AK-000845");
        assertThat(w.getProductName()).isEqualTo("\u00C1o kho\u00E1c denim");
        assertThat(w.getFeeCharged()).isEqualByComparingTo("30000");
        assertThat(w.getPickupDeadline()).isEqualTo(now.plusSeconds(3600));

        assertThat(result.getPendingEndOfTerm()).hasSize(1);
        MemberTasksResponse.PendingEndOfTermItem e = result.getPendingEndOfTerm().get(0);
        assertThat(e.getId()).isEqualTo(decision.getId());
        assertThat(e.getProductId()).isEqualTo("Q7-AK-000845");
        assertThat(e.getProductName()).isEqualTo("\u00C1o kho\u00E1c denim");
        assertThat(e.getDeadline()).isEqualTo(now.plusSeconds(7200));

        assertThat(result.getPendingDegradedItems()).hasSize(1);
        MemberTasksResponse.PendingDegradedItemItem d = result.getPendingDegradedItems().get(0);
        assertThat(d.getId()).isEqualTo(degradedCase.getId());
        assertThat(d.getProductId()).isEqualTo("Q7-AK-000845");
        assertThat(d.getProductName()).isEqualTo("\u00C1o kho\u00E1c denim");
        assertThat(d.getPaidAmount()).isEqualByComparingTo("60000");
        assertThat(d.getDecidedAt()).isEqualTo(now.plusSeconds(1800));

        assertThat(result.getPendingInvalidReturns()).hasSize(1);
        MemberTasksResponse.PendingInvalidReturnItem r = result.getPendingInvalidReturns().get(0);
        assertThat(r.getId()).isEqualTo(invalidReturn.getId());
        assertThat(r.getProductId()).isEqualTo("Q7-AK-000845");
        assertThat(r.getProductName()).isEqualTo("\u00C1o kho\u00E1c denim");
        assertThat(r.getPickupDeadline()).isEqualTo(now.plusSeconds(600));
        assertThat(r.getCreatedAt()).isEqualTo(now);
    }

    @Test
    @DisplayName("getTasks: pendingWithdrawals trả feePaid/feePaidAt — đã trả phí, chưa trả phí, miễn phí")
    void getTasks_pendingWithdrawals_exposeFeePaymentStatus() {
        Instant paidAt = Instant.parse("2026-12-09T02:30:00Z");
        Product product = Product.builder().id("Q7-AK-000845").name("Áo khoác denim").member(member)
                .status(ProductStatus.WITHDRAWN).build();
        ItemWithdrawalRequest paid = ItemWithdrawalRequest.builder().id(UUID.randomUUID())
                .product(product).member(member).feeCharged(new BigDecimal("30000")).feePaidAt(paidAt).build();
        ItemWithdrawalRequest unpaid = ItemWithdrawalRequest.builder().id(UUID.randomUUID())
                .product(product).member(member).feeCharged(new BigDecimal("30000")).build();
        ItemWithdrawalRequest free = ItemWithdrawalRequest.builder().id(UUID.randomUUID())
                .product(product).member(member).feeCharged(BigDecimal.ZERO).build();

        when(memberProfileRepository.existsById(memberId)).thenReturn(true);
        when(itemWithdrawalRequestRepository.findByMember_IdAndProduct_Warehouse_IdAndStatusOrderByCreatedAtAsc(
                memberId, warehouseId, ItemWithdrawalStatus.PENDING_PICKUP)).thenReturn(List.of(paid, unpaid, free));

        List<MemberTasksResponse.PendingWithdrawalItem> items =
                service.getTasks(moderatorWithWarehouse, memberId).getPendingWithdrawals();

        assertThat(items).extracting(MemberTasksResponse.PendingWithdrawalItem::getId)
                .containsExactly(paid.getId(), unpaid.getId(), free.getId());
        // Đã trả phí: mở khóa bàn giao, có thời điểm trả
        assertThat(items.get(0).getFeePaid()).isTrue();
        assertThat(items.get(0).getFeePaidAt()).isEqualTo(paidAt);
        // Có phí mà chưa trả: vẫn khóa bàn giao
        assertThat(items.get(1).getFeePaid()).isFalse();
        assertThat(items.get(1).getFeePaidAt()).isNull();
        // Miễn phí: coi như đã xong, dù không có feePaidAt
        assertThat(items.get(2).getFeePaid()).isTrue();
        assertThat(items.get(2).getFeePaidAt()).isNull();
    }

    // ---------------------------------------------------------------- confirmIdentity

    @Test
    @DisplayName("confirmIdentity: account không tồn tại -> ACCOUNT_NOT_FOUND")
    void confirmIdentity_accountNotFound_throws() {
        when(accountRepository.findById(memberId)).thenReturn(Optional.empty());

        assertErrorCode(() -> service.confirmIdentity(moderator, memberId), ErrorCode.ACCOUNT_NOT_FOUND);

        verify(identityConfirmationRepository, never()).save(any());
    }

    @Test
    @DisplayName("confirmIdentity: chưa có bản ghi -> tạo mới, hết hạn sau 15 phút")
    void confirmIdentity_firstTime_createsConfirmation() {
        when(accountRepository.findById(memberId)).thenReturn(Optional.of(member));
        when(identityConfirmationRepository.findById(memberId)).thenReturn(Optional.empty());

        service.confirmIdentity(moderator, memberId);

        ArgumentCaptor<CounterIdentityConfirmation> captor = ArgumentCaptor.forClass(CounterIdentityConfirmation.class);
        verify(identityConfirmationRepository).save(captor.capture());
        CounterIdentityConfirmation saved = captor.getValue();

        assertThat(saved.getAccountId()).isEqualTo(memberId);
        assertThat(saved.getConfirmedBy()).isSameAs(moderator);
        assertThat(saved.getExpiresAt()).isAfter(saved.getConfirmedAt());
        assertThat(saved.getExpiresAt()).isEqualTo(saved.getConfirmedAt().plus(15, ChronoUnit.MINUTES));
    }

    @Test
    @DisplayName("confirmIdentity: đã có bản ghi cũ -> ghi đè lại thời điểm xác nhận")
    void confirmIdentity_existing_overwrites() {
        when(accountRepository.findById(memberId)).thenReturn(Optional.of(member));
        when(identityConfirmationRepository.findById(memberId)).thenReturn(Optional.of(validConfirmation));

        service.confirmIdentity(moderator, memberId);

        ArgumentCaptor<CounterIdentityConfirmation> captor = ArgumentCaptor.forClass(CounterIdentityConfirmation.class);
        verify(identityConfirmationRepository).save(captor.capture());

        assertThat(captor.getValue()).isSameAs(validConfirmation);
        assertThat(captor.getValue().getConfirmedBy()).isSameAs(moderator);
    }

    // ---------------------------------------------------------------- handover - validation chung

    @Test
    @DisplayName("handover: context không hợp lệ -> COUNTER_CONTEXT_INVALID, không đụng tới identity/record")
    void handover_invalidContext_throws() {
        CounterHandoverRequest request = request("NOT_A_CONTEXT", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_CONTEXT_INVALID);

        verifyNoInteractions(identityConfirmationRepository);
        verifyNoRecordRepoTouched();
    }

    @Test
    @DisplayName("handover: chưa xác nhận danh tính -> COUNTER_IDENTITY_NOT_CONFIRMED")
    void handover_identityNotConfirmed_throws() {
        when(identityConfirmationRepository.findById(memberId)).thenReturn(Optional.empty());
        CounterHandoverRequest request = request("ITEM_WITHDRAWAL", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_IDENTITY_NOT_CONFIRMED);

        verifyNoRecordRepoTouched();
    }

    @Test
    @DisplayName("handover: xác nhận danh tính đã hết hạn -> COUNTER_IDENTITY_NOT_CONFIRMED")
    void handover_identityExpired_throws() {
        CounterIdentityConfirmation expired = CounterIdentityConfirmation.builder()
                .accountId(memberId)
                .confirmedAt(Instant.now().minus(20, ChronoUnit.MINUTES))
                .expiresAt(Instant.now().minus(5, ChronoUnit.MINUTES))
                .confirmedBy(moderator)
                .build();
        when(identityConfirmationRepository.findById(memberId)).thenReturn(Optional.of(expired));
        CounterHandoverRequest request = request("ITEM_WITHDRAWAL", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_IDENTITY_NOT_CONFIRMED);

        verifyNoRecordRepoTouched();
    }

    @Test
    @DisplayName("handover: refId không phải UUID hợp lệ -> COUNTER_RECORD_NOT_FOUND")
    void handover_malformedRefId_throws() {
        CounterHandoverRequest request = request("ITEM_WITHDRAWAL", memberId, "iwr-001");

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verifyNoRecordRepoTouched();
    }

    // ---------------------------------------------------------------- handover - ITEM_WITHDRAWAL

    private static final String ITEM_WITHDRAWAL_PRODUCT_ID = "Q7-AK-000845";

    private ItemWithdrawalRequest itemWithdrawalRequest(Account owner, ItemWithdrawalStatus status) {
        Warehouse warehouse = moderator.getWarehouse();
        // Hàng đã ngừng bán nhưng vẫn trong kho cho tới lúc bàn giao.
        Product product = Product.builder()
                .id(ITEM_WITHDRAWAL_PRODUCT_ID)
                .member(owner)
                .warehouse(warehouse)
                .status(ProductStatus.WAREHOUSE)
                .build();
        lenient().when(productRepository.findByIdForUpdate(ITEM_WITHDRAWAL_PRODUCT_ID))
                .thenReturn(Optional.of(product));

        return ItemWithdrawalRequest.builder()
                .id(refId)
                .member(owner)
                .product(product)
                .status(status)
                .pickupDeadline(Instant.now().plus(1, ChronoUnit.DAYS))
                .build();
    }

    @Test
    @DisplayName("handover ITEM_WITHDRAWAL: thành công -> COMPLETED + completedAt")
    void handover_itemWithdrawal_success() {
        ItemWithdrawalRequest withdrawal = itemWithdrawalRequest(member, ItemWithdrawalStatus.PENDING_PICKUP);
        when(itemWithdrawalRequestRepository.findById(refId)).thenReturn(Optional.of(withdrawal));
        CounterHandoverRequest request = request("ITEM_WITHDRAWAL", memberId, refId.toString());

        service.handover(moderator, request);

        assertThat(withdrawal.getStatus()).isEqualTo(ItemWithdrawalStatus.COMPLETED);
        assertThat(withdrawal.getCompletedAt()).isNotNull();
        verify(itemWithdrawalRequestRepository).save(withdrawal);
        assertThat(withdrawal.getProduct().getStatus()).isEqualTo(ProductStatus.WITHDRAWN);
        verify(productRepository).findByIdForUpdate(ITEM_WITHDRAWAL_PRODUCT_ID);
        verify(productRepository).save(withdrawal.getProduct());

        verify(queueService).dequeue(QueueType.WITHDRAWAL, refId.toString());
    }

    @Test
    void handover_itemWithdrawal_unpaidFee_blocksWithoutChangingStatusOrDequeuing() {
        ItemWithdrawalRequest withdrawal = itemWithdrawalRequest(member, ItemWithdrawalStatus.PENDING_PICKUP);
        withdrawal.setFeeCharged(new BigDecimal("20000"));
        withdrawal.setFeePaidAt(null);
        Instant deadline = Instant.now().plus(15, ChronoUnit.MINUTES);
        withdrawal.setFeePaymentDeadline(deadline);
        when(itemWithdrawalRequestRepository.findById(refId)).thenReturn(Optional.of(withdrawal));

        assertErrorCode(() -> service.handover(moderator, request("ITEM_WITHDRAWAL", memberId, refId.toString())),
                ErrorCode.WITHDRAWAL_FEE_NOT_PAID);

        assertThat(withdrawal.getStatus()).isEqualTo(ItemWithdrawalStatus.PENDING_PICKUP);
        assertThat(withdrawal.getCompletedAt()).isNull();
        assertThat(withdrawal.getFeePaidAt()).isNull();
        assertThat(withdrawal.getFeePaymentDeadline()).isEqualTo(deadline);
        verify(itemWithdrawalRequestRepository, never()).save(any());
        verifyNoInteractions(queueService, auditLogger);
        verifyNoInteractions(productRepository);
    }

    @Test
    void handover_itemWithdrawal_paidFee_succeedsAndRetainsPaymentRecord() {
        ItemWithdrawalRequest withdrawal = itemWithdrawalRequest(member, ItemWithdrawalStatus.PENDING_PICKUP);
        withdrawal.setFeeCharged(new BigDecimal("20000"));
        Instant paidAt = Instant.now().minusSeconds(30);
        withdrawal.setFeePaidAt(paidAt);
        when(itemWithdrawalRequestRepository.findById(refId)).thenReturn(Optional.of(withdrawal));

        service.handover(moderator, request("ITEM_WITHDRAWAL", memberId, refId.toString()));

        assertThat(withdrawal.getStatus()).isEqualTo(ItemWithdrawalStatus.COMPLETED);
        assertThat(withdrawal.getFeePaidAt()).isEqualTo(paidAt);
        assertThat(withdrawal.getFeeCharged()).isEqualByComparingTo("20000");
        verify(queueService).dequeue(QueueType.WITHDRAWAL, refId.toString());
    }

    @Test
    void handover_itemWithdrawal_zeroFee_doesNotRequirePayment() {
        ItemWithdrawalRequest withdrawal = itemWithdrawalRequest(member, ItemWithdrawalStatus.PENDING_PICKUP);
        withdrawal.setFeeCharged(BigDecimal.ZERO);
        withdrawal.setFeePaidAt(null);
        when(itemWithdrawalRequestRepository.findById(refId)).thenReturn(Optional.of(withdrawal));

        service.handover(moderator, request("ITEM_WITHDRAWAL", memberId, refId.toString()));

        assertThat(withdrawal.getStatus()).isEqualTo(ItemWithdrawalStatus.COMPLETED);
        verify(queueService).dequeue(QueueType.WITHDRAWAL, refId.toString());
    }

    @Test
    void handover_itemWithdrawal_legacyWithdrawnProductIsNotSavedAgain() {
        ItemWithdrawalRequest withdrawal = itemWithdrawalRequest(member, ItemWithdrawalStatus.PENDING_PICKUP);
        withdrawal.getProduct().setStatus(ProductStatus.WITHDRAWN);
        when(itemWithdrawalRequestRepository.findById(refId)).thenReturn(Optional.of(withdrawal));

        service.handover(moderator, request("ITEM_WITHDRAWAL", memberId, refId.toString()));

        assertThat(withdrawal.getStatus()).isEqualTo(ItemWithdrawalStatus.COMPLETED);
        verify(productRepository).findByIdForUpdate(ITEM_WITHDRAWAL_PRODUCT_ID);
        verify(productRepository, never()).save(any());
        verify(queueService).dequeue(QueueType.WITHDRAWAL, refId.toString());
    }

    @Test
    void handover_itemWithdrawal_missingProductDoesNotDequeue() {
        ItemWithdrawalRequest withdrawal = itemWithdrawalRequest(member, ItemWithdrawalStatus.PENDING_PICKUP);
        when(itemWithdrawalRequestRepository.findById(refId)).thenReturn(Optional.of(withdrawal));
        when(productRepository.findByIdForUpdate(ITEM_WITHDRAWAL_PRODUCT_ID)).thenReturn(Optional.empty());

        assertErrorCode(() -> service.handover(moderator, request("ITEM_WITHDRAWAL", memberId, refId.toString())),
                ErrorCode.PRODUCT_NOT_FOUND);

        verifyNoInteractions(queueService, auditLogger);
    }

    @Test
    @DisplayName("handover ITEM_WITHDRAWAL: không tìm thấy refId -> COUNTER_RECORD_NOT_FOUND")
    void handover_itemWithdrawal_notFound_throws() {
        when(itemWithdrawalRequestRepository.findById(refId)).thenReturn(Optional.empty());
        CounterHandoverRequest request = request("ITEM_WITHDRAWAL", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(itemWithdrawalRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover ITEM_WITHDRAWAL: refId thuộc member khác -> COUNTER_RECORD_NOT_FOUND")
    void handover_itemWithdrawal_wrongOwner_throws() {
        Account other = Account.builder().id(UUID.randomUUID()).build();
        ItemWithdrawalRequest withdrawal = itemWithdrawalRequest(other, ItemWithdrawalStatus.PENDING_PICKUP);
        when(itemWithdrawalRequestRepository.findById(refId)).thenReturn(Optional.of(withdrawal));
        CounterHandoverRequest request = request("ITEM_WITHDRAWAL", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(itemWithdrawalRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover ITEM_WITHDRAWAL: đã COMPLETED trước đó -> COUNTER_RECORD_NOT_FOUND")
    void handover_itemWithdrawal_alreadyCompleted_throws() {
        ItemWithdrawalRequest withdrawal = itemWithdrawalRequest(member, ItemWithdrawalStatus.COMPLETED);
        when(itemWithdrawalRequestRepository.findById(refId)).thenReturn(Optional.of(withdrawal));
        CounterHandoverRequest request = request("ITEM_WITHDRAWAL", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(itemWithdrawalRequestRepository, never()).save(any());
    }

    // ---------------------------------------------------------------- handover - END_OF_TERM_TAKE_BACK

    private EndOfTermDecision endOfTermDecision(Account owner, EndOfTermChoice choice, Instant takenBackAt) {
        Product product = Product.builder().id("SKU-001").member(owner).warehouse(moderator.getWarehouse())
                .status(ProductStatus.WITHDRAWN).build();
        return EndOfTermDecision.builder()
                .id(refId)
                .product(product)
                .decision(choice)
                .decidedAt(choice != null ? Instant.now() : null)
                .deadline(Instant.now().plus(1, ChronoUnit.DAYS))
                .takenBackAt(takenBackAt)
                .build();
    }

    @Test
    @DisplayName("handover END_OF_TERM_TAKE_BACK: thành công -> takenBackAt được set")
    void handover_endOfTerm_success() {
        EndOfTermDecision decision = endOfTermDecision(member, EndOfTermChoice.TAKE_BACK, null);
        when(endOfTermDecisionRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(decision));
        when(productRepository.findByIdForUpdate("SKU-001")).thenReturn(Optional.of(decision.getProduct()));
        CounterHandoverRequest request = request("END_OF_TERM_TAKE_BACK", memberId, refId.toString());

        service.handover(moderator, request);

        assertThat(decision.getTakenBackAt()).isNotNull();
        verify(endOfTermDecisionRepository).findByIdForUpdate(refId);
        verify(productRepository).findByIdForUpdate("SKU-001");
        verify(endOfTermDecisionRepository).save(decision);
    }

    @Test
    @DisplayName("handover END_OF_TERM_TAKE_BACK: UNCLAIMED và DONATED bị từ chối, không cập nhật quyết định")
    void handover_endOfTerm_nonWithdrawnProduct_isRejected() {
        for (ProductStatus status : List.of(ProductStatus.UNCLAIMED, ProductStatus.DONATED)) {
            EndOfTermDecision decision = endOfTermDecision(member, EndOfTermChoice.TAKE_BACK, null);
            decision.getProduct().setStatus(status);
            when(endOfTermDecisionRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(decision));
            when(productRepository.findByIdForUpdate("SKU-001")).thenReturn(Optional.of(decision.getProduct()));
            CounterHandoverRequest request = request("END_OF_TERM_TAKE_BACK", memberId, refId.toString());

            assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_ITEM_NOT_WITHDRAWN);

            assertThat(decision.getTakenBackAt()).isNull();
            verify(endOfTermDecisionRepository, never()).save(decision);
            verify(productRepository, never()).save(any());
            org.mockito.Mockito.reset(endOfTermDecisionRepository, productRepository);
        }
    }

    @Test
    @DisplayName("handover END_OF_TERM_TAKE_BACK: không tìm thấy refId -> COUNTER_RECORD_NOT_FOUND")
    void handover_endOfTerm_notFound_throws() {
        when(endOfTermDecisionRepository.findByIdForUpdate(refId)).thenReturn(Optional.empty());
        CounterHandoverRequest request = request("END_OF_TERM_TAKE_BACK", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(endOfTermDecisionRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover END_OF_TERM_TAKE_BACK: quyết định không phải TAKE_BACK -> COUNTER_RECORD_NOT_FOUND")
    void handover_endOfTerm_notTakeBack_throws() {
        EndOfTermDecision decision = endOfTermDecision(member, EndOfTermChoice.RE_CONSIGN, null);
        when(endOfTermDecisionRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(decision));
        CounterHandoverRequest request = request("END_OF_TERM_TAKE_BACK", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(endOfTermDecisionRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover END_OF_TERM_TAKE_BACK: đã bàn giao trước đó -> COUNTER_RECORD_NOT_FOUND")
    void handover_endOfTerm_alreadyTakenBack_throws() {
        EndOfTermDecision decision = endOfTermDecision(member, EndOfTermChoice.TAKE_BACK, Instant.now().minus(1, ChronoUnit.DAYS));
        when(endOfTermDecisionRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(decision));
        CounterHandoverRequest request = request("END_OF_TERM_TAKE_BACK", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(endOfTermDecisionRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover END_OF_TERM_TAKE_BACK: sản phẩm không thuộc member này -> COUNTER_RECORD_NOT_FOUND")
    void handover_endOfTerm_wrongOwner_throws() {
        Account other = Account.builder().id(UUID.randomUUID()).build();
        EndOfTermDecision decision = endOfTermDecision(other, EndOfTermChoice.TAKE_BACK, null);
        when(endOfTermDecisionRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(decision));
        CounterHandoverRequest request = request("END_OF_TERM_TAKE_BACK", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(endOfTermDecisionRepository, never()).save(any());
    }

    // ---------------------------------------------------------------- handover - INVALID_RETURN_PICKUP

    private ReturnRequest returnRequest(Account buyer, ReturnRequestStatus status,
                                        InvalidReturnChoice choice, Instant pickedUpAt) {
        Order order = Order.builder().id(UUID.randomUUID()).buyer(buyer).warehouse(moderatorWithWarehouse.getWarehouse()).build();
        return ReturnRequest.builder()
                .id(refId)
                .order(order)
                .reason("Không đúng mô tả")
                .status(status)
                .invalidReturnChoice(choice)
                .pickedUpAt(pickedUpAt)
                .handoverDeadline(Instant.now().plus(3, ChronoUnit.DAYS))
                .build();
    }

    @Test
    @DisplayName("handover INVALID_RETURN_PICKUP: thành công -> pickedUpAt, resolvedAt, resolutionNote được set và ghi audit log")
    void handover_invalidReturnPickup_success() {
        ReturnRequest returnRequest = returnRequest(member, ReturnRequestStatus.INVALID,
                InvalidReturnChoice.WAREHOUSE_PICKUP, null);
        when(returnRequestRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(returnRequest));
        CounterHandoverRequest request = request("INVALID_RETURN_PICKUP", memberId, refId.toString());

        service.handover(moderatorWithWarehouse, request);

        assertThat(returnRequest.getPickedUpAt()).isNotNull();
        assertThat(returnRequest.getResolvedAt()).isNotNull();
        assertThat(returnRequest.getResolutionNote()).isEqualTo("Người mua đã nhận lại hàng tại quầy");
        verify(returnRequestRepository).save(returnRequest);
        verify(auditLogger).logWarehouseOp(eq(moderatorWithWarehouse), eq(moderatorWithWarehouse.getWarehouse()),
                any(), eq("HANDOVER_INVALID_RETURN"), eq("RETURN_REQUEST"), eq(refId.toString()), eq("HANDED_OVER"), any());
    }

    @Test
    @DisplayName("handover INVALID_RETURN_PICKUP: không tìm thấy refId -> COUNTER_RECORD_NOT_FOUND")
    void handover_invalidReturnPickup_notFound_throws() {
        when(returnRequestRepository.findByIdForUpdate(refId)).thenReturn(Optional.empty());
        CounterHandoverRequest request = request("INVALID_RETURN_PICKUP", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover INVALID_RETURN_PICKUP: status không phải INVALID -> COUNTER_RECORD_NOT_FOUND")
    void handover_invalidReturnPickup_wrongStatus_throws() {
        ReturnRequest returnRequest = returnRequest(member, ReturnRequestStatus.INSPECTING,
                null, null);
        when(returnRequestRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(returnRequest));
        CounterHandoverRequest request = request("INVALID_RETURN_PICKUP", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover INVALID_RETURN_PICKUP: Member chọn SHIP_BACK, không phải nhận tại kho -> COUNTER_RECORD_NOT_FOUND")
    void handover_invalidReturnPickup_shipBackChoice_throws() {
        ReturnRequest returnRequest = returnRequest(member, ReturnRequestStatus.INVALID,
                InvalidReturnChoice.SHIP_BACK, null);
        when(returnRequestRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(returnRequest));
        CounterHandoverRequest request = request("INVALID_RETURN_PICKUP", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover INVALID_RETURN_PICKUP: đã nhận hàng trước đó -> COUNTER_RECORD_NOT_FOUND")
    void handover_invalidReturnPickup_alreadyPickedUp_throws() {
        ReturnRequest returnRequest = returnRequest(member, ReturnRequestStatus.INVALID,
                InvalidReturnChoice.WAREHOUSE_PICKUP, Instant.now().minus(1, ChronoUnit.DAYS));
        when(returnRequestRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(returnRequest));
        CounterHandoverRequest request = request("INVALID_RETURN_PICKUP", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover INVALID_RETURN_PICKUP: yêu cầu đã đóng vì quá hạn (món đã vô thừa nhận) -> COUNTER_RECORD_NOT_FOUND")
    void handover_invalidReturnPickup_alreadyExpired_throws() {
        ReturnRequest returnRequest = returnRequest(member, ReturnRequestStatus.INVALID,
                InvalidReturnChoice.WAREHOUSE_PICKUP, null);
        returnRequest.setResolvedAt(Instant.now().minus(1, ChronoUnit.HOURS));
        when(returnRequestRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(returnRequest));
        CounterHandoverRequest request = request("INVALID_RETURN_PICKUP", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover INVALID_RETURN_PICKUP: không phải người mua trong đơn -> COUNTER_RECORD_NOT_FOUND")
    void handover_invalidReturnPickup_wrongBuyer_throws() {
        Account other = Account.builder().id(UUID.randomUUID()).build();
        ReturnRequest returnRequest = returnRequest(other, ReturnRequestStatus.INVALID,
                InvalidReturnChoice.WAREHOUSE_PICKUP, null);
        when(returnRequestRepository.findByIdForUpdate(refId)).thenReturn(Optional.of(returnRequest));
        CounterHandoverRequest request = request("INVALID_RETURN_PICKUP", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(returnRequestRepository, never()).save(any());
    }

    // ---------------------------------------------------------------- handover - DEGRADED_ITEM_PICKUP

    private DegradedItemCase degradedItemCase(Account owner, DegradedItemChoice choice, Instant pickedUpAt) {
        Product product = Product.builder().id("SKU-002").member(owner).warehouse(moderator.getWarehouse()).build();
        return DegradedItemCase.builder()
                .id(refId)
                .product(product)
                .choice(choice)
                .pickedUpAt(pickedUpAt)
                .build();
    }

    @Test
    @DisplayName("handover DEGRADED_ITEM_PICKUP: thành công -> pickedUpAt được set")
    void handover_degradedItemPickup_success() {
        DegradedItemCase degradedCase = degradedItemCase(member, DegradedItemChoice.PARTIAL_WITH_ITEM_BACK, null);
        when(degradedItemCaseRepository.findById(refId)).thenReturn(Optional.of(degradedCase));
        CounterHandoverRequest request = request("DEGRADED_ITEM_PICKUP", memberId, refId.toString());

        service.handover(moderator, request);

        assertThat(degradedCase.getPickedUpAt()).isNotNull();
        verify(degradedItemCaseRepository).save(degradedCase);
    }

    @Test
    @DisplayName("handover DEGRADED_ITEM_PICKUP: không tìm thấy refId -> COUNTER_RECORD_NOT_FOUND")
    void handover_degradedItemPickup_notFound_throws() {
        when(degradedItemCaseRepository.findById(refId)).thenReturn(Optional.empty());
        CounterHandoverRequest request = request("DEGRADED_ITEM_PICKUP", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(degradedItemCaseRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover DEGRADED_ITEM_PICKUP: choice là FULL_COMPENSATION (không có hàng để lấy) -> COUNTER_RECORD_NOT_FOUND")
    void handover_degradedItemPickup_fullCompensation_throws() {
        DegradedItemCase degradedCase = degradedItemCase(member, DegradedItemChoice.FULL_COMPENSATION, null);
        when(degradedItemCaseRepository.findById(refId)).thenReturn(Optional.of(degradedCase));
        CounterHandoverRequest request = request("DEGRADED_ITEM_PICKUP", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(degradedItemCaseRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover DEGRADED_ITEM_PICKUP: đã nhận hàng trước đó -> COUNTER_RECORD_NOT_FOUND")
    void handover_degradedItemPickup_alreadyPickedUp_throws() {
        DegradedItemCase degradedCase = degradedItemCase(member, DegradedItemChoice.PARTIAL_WITH_ITEM_BACK,
                Instant.now().minus(1, ChronoUnit.DAYS));
        when(degradedItemCaseRepository.findById(refId)).thenReturn(Optional.of(degradedCase));
        CounterHandoverRequest request = request("DEGRADED_ITEM_PICKUP", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(degradedItemCaseRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover DEGRADED_ITEM_PICKUP: sản phẩm không thuộc member này -> COUNTER_RECORD_NOT_FOUND")
    void handover_degradedItemPickup_wrongOwner_throws() {
        Account other = Account.builder().id(UUID.randomUUID()).build();
        DegradedItemCase degradedCase = degradedItemCase(other, DegradedItemChoice.PARTIAL_WITH_ITEM_BACK, null);
        when(degradedItemCaseRepository.findById(refId)).thenReturn(Optional.of(degradedCase));
        CounterHandoverRequest request = request("DEGRADED_ITEM_PICKUP", memberId, refId.toString());

        assertErrorCode(() -> service.handover(moderator, request), ErrorCode.COUNTER_RECORD_NOT_FOUND);

        verify(degradedItemCaseRepository, never()).save(any());
    }

    // ---------------------------------------------------------------- handover - RETURN_TO_SELLER_PICKUP

    private ReturnRequest returnToSellerRequest(Account seller, ReturnedItemAction action, Instant sellerPickedUpAt) {
        Account buyer = Account.builder().id(UUID.randomUUID()).build();
        Order order = Order.builder().id(UUID.randomUUID()).orderNo("ORD-RTS").buyer(buyer)
                .warehouse(moderator.getWarehouse()).build();
        Product product = Product.builder().id("SKU-RTS").member(seller).warehouse(moderator.getWarehouse()).build();
        OrderItem orderItem = OrderItem.builder().order(order).product(product).build();
        lenient().when(orderItemRepository.findAllByOrder_IdInOrderByIdAsc(List.of(order.getId())))
                .thenReturn(List.of(orderItem));
        return ReturnRequest.builder()
                .id(refId)
                .order(order)
                .reason("Không vừa")
                .status(ReturnRequestStatus.VALID)
                .itemAction(action)
                .sellerPickedUpAt(sellerPickedUpAt)
                .handoverDeadline(Instant.now())
                .build();
    }

    @Test
    @DisplayName("handover RETURN_TO_SELLER_PICKUP: thành công -> sellerPickedUpAt được set và ghi audit log")
    void handover_returnToSellerPickup_success() {
        ReturnRequest returnRequest = returnToSellerRequest(member, ReturnedItemAction.RETURN_TO_SELLER, null);
        when(returnRequestRepository.findById(refId)).thenReturn(Optional.of(returnRequest));

        service.handover(moderator, request("RETURN_TO_SELLER_PICKUP", memberId, refId.toString()));

        assertThat(returnRequest.getSellerPickedUpAt()).isNotNull();
        verify(returnRequestRepository).save(returnRequest);
        verify(auditLogger).logWarehouseOp(any(), any(), any(), eq("HANDOVER_RETURN_TO_SELLER"),
                eq("RETURN_REQUEST"), eq(refId.toString()), eq("HANDED_OVER"), eq("ORD-RTS"));
    }

    @Test
    @DisplayName("handover RETURN_TO_SELLER_PICKUP: phương án không phải RETURN_TO_SELLER -> COUNTER_RECORD_NOT_FOUND")
    void handover_returnToSellerPickup_wrongAction_throws() {
        ReturnRequest returnRequest = returnToSellerRequest(member, ReturnedItemAction.RELIST, null);
        when(returnRequestRepository.findById(refId)).thenReturn(Optional.of(returnRequest));

        assertErrorCode(() -> service.handover(moderator, request("RETURN_TO_SELLER_PICKUP", memberId, refId.toString())),
                ErrorCode.COUNTER_RECORD_NOT_FOUND);
        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover RETURN_TO_SELLER_PICKUP: đã nhận trước đó -> COUNTER_RECORD_NOT_FOUND")
    void handover_returnToSellerPickup_alreadyPickedUp_throws() {
        ReturnRequest returnRequest = returnToSellerRequest(member, ReturnedItemAction.RETURN_TO_SELLER,
                Instant.now().minus(1, ChronoUnit.HOURS));
        when(returnRequestRepository.findById(refId)).thenReturn(Optional.of(returnRequest));

        assertErrorCode(() -> service.handover(moderator, request("RETURN_TO_SELLER_PICKUP", memberId, refId.toString())),
                ErrorCode.COUNTER_RECORD_NOT_FOUND);
        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover RETURN_TO_SELLER_PICKUP: sản phẩm không thuộc member này -> COUNTER_RECORD_NOT_FOUND")
    void handover_returnToSellerPickup_wrongOwner_throws() {
        Account other = Account.builder().id(UUID.randomUUID()).build();
        ReturnRequest returnRequest = returnToSellerRequest(other, ReturnedItemAction.RETURN_TO_SELLER, null);
        when(returnRequestRepository.findById(refId)).thenReturn(Optional.of(returnRequest));

        assertErrorCode(() -> service.handover(moderator, request("RETURN_TO_SELLER_PICKUP", memberId, refId.toString())),
                ErrorCode.COUNTER_RECORD_NOT_FOUND);
        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("handover RETURN_TO_SELLER_PICKUP: kho khác -> Forbidden, không đổi dữ liệu")
    void handover_returnToSellerPickup_foreignWarehouse_throws() {
        ReturnRequest returnRequest = returnToSellerRequest(member, ReturnedItemAction.RETURN_TO_SELLER, null);
        returnRequest.getOrder().setWarehouse(Warehouse.builder().id(UUID.randomUUID()).build());
        when(returnRequestRepository.findById(refId)).thenReturn(Optional.of(returnRequest));

        assertThatThrownBy(() -> service.handover(moderator, request("RETURN_TO_SELLER_PICKUP", memberId, refId.toString())))
                .isInstanceOf(com.rehome.rehome.exception.ForbiddenException.class);
        verify(returnRequestRepository, never()).save(any());
    }
}
