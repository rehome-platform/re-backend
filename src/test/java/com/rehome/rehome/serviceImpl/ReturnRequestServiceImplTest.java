package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.client.GhnApi;
import com.rehome.rehome.dto.request.CreateReturnRequestRequest;
import com.rehome.rehome.dto.request.GhnCreateOrderRequest;
import com.rehome.rehome.dto.request.InvalidReturnChoiceRequest;
import com.rehome.rehome.dto.request.MarkLostRequest;
import com.rehome.rehome.dto.request.RejectReturnRequestRequest;
import com.rehome.rehome.dto.request.ResolveReturnRequestRequest;
import com.rehome.rehome.dto.request.StartInspectionRequest;
import com.rehome.rehome.dto.response.GhnCreateOrderResponse;
import com.rehome.rehome.dto.response.PageResponse;
import com.rehome.rehome.dto.response.ReturnRequestResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.OrderStatus;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.enums.QueueType;
import com.rehome.rehome.entity.enums.ReturnRequestStatus;
import com.rehome.rehome.entity.enums.ReturnedItemAction;
import com.rehome.rehome.entity.marketplace.DegradedItemCase;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.ReturnRequest;
import com.rehome.rehome.entity.marketplace.ReturnRequestPhoto;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.exception.BadRequestException;
import com.rehome.rehome.exception.ConflictException;
import com.rehome.rehome.exception.ForbiddenException;
import com.rehome.rehome.exception.GhnException;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.DegradedItemCaseRepository;
import com.rehome.rehome.repository.OrderItemRepository;
import com.rehome.rehome.repository.OrderRepository;
import com.rehome.rehome.repository.ReturnRequestPhotoRepository;
import com.rehome.rehome.repository.ReturnRequestRepository;
import com.rehome.rehome.service.OrderService;
import com.rehome.rehome.service.QueueService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import com.rehome.rehome.constant.SystemConfigKeys;
import com.rehome.rehome.service.SystemConfigReader;
import static org.mockito.ArgumentMatchers.anyInt;
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReturnRequestServiceImplTest {
    @org.mockito.Mock private com.rehome.rehome.component.BusinessNotifications businessNotifications;


    private static final String EMAIL = "buyer@rehome.com";
    private static final String TOKEN = "ghn-token";
    private static final String SHOP_ID = "ghn-shop";

    private static final UUID BUYER_ID = UUID.randomUUID();
    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final UUID RR_ID = UUID.randomUUID();

    @Mock private AccountRepository accountRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private ReturnRequestRepository returnRequestRepository;
    @Mock private ReturnRequestPhotoRepository returnRequestPhotoRepository;
    @Mock private DegradedItemCaseRepository degradedItemCaseRepository;
    @Mock private com.rehome.rehome.repository.ProductRepository productRepository;
    @Mock private com.rehome.rehome.service.ContentModerationService moderation;
    @Mock private com.rehome.rehome.repository.MemberProfileRepository memberProfileRepository;
    @Mock private com.rehome.rehome.repository.ProductPhotoRepository productPhotoRepository;
    @Mock private com.rehome.rehome.repository.ShippingAddressRepository shippingAddressRepository;
    @Mock private OrderService orderService;
    @Mock private QueueService queueService;
    @Mock private com.rehome.rehome.component.AuditLogger auditLogger;
    @Mock private GhnApi ghnApi;
    @Mock private com.rehome.rehome.client.GhnShippingFeeCalculator ghnShippingFeeCalculator;
    @Mock private com.rehome.rehome.service.SystemConfigReader systemConfigReader;
    @Mock private com.rehome.rehome.service.DegradedItemCaseService degradedItemCaseService;
    @Mock private com.rehome.rehome.service.EndOfTermDecisionService endOfTermDecisionService;

    @InjectMocks
    private ReturnRequestServiceImpl service;

    private Account buyer;
    private Account moderator;
    private Order order;

    @BeforeEach
    void setUp() {
        when(systemConfigReader.getInt(eq(SystemConfigKeys.RETURN_REQUEST_WINDOW_DAYS), anyInt())).thenReturn(3);
        when(systemConfigReader.getInt(eq(SystemConfigKeys.RETURN_HANDOVER_CARRIER_DAYS), anyInt())).thenReturn(3);
        when(systemConfigReader.getInt(eq(SystemConfigKeys.COUNTER_PICKUP_DAYS), anyInt())).thenReturn(7);
        ReflectionTestUtils.setField(service, "ghnFallbackOnError", false);
        ReflectionTestUtils.setField(service, "ghnToken", TOKEN);
        ReflectionTestUtils.setField(service, "ghnShopId", SHOP_ID);
        ReflectionTestUtils.setField(service, "defaultPackageWeightGrams", 500);
        ReflectionTestUtils.setField(service, "defaultPackageLengthCm", 20);
        ReflectionTestUtils.setField(service, "defaultPackageWidthCm", 15);
        ReflectionTestUtils.setField(service, "defaultPackageHeightCm", 10);

        buyer = mock(Account.class);
        when(buyer.getId()).thenReturn(BUYER_ID);

        moderator = mock(Account.class);

        order = mock(Order.class);
        when(order.getId()).thenReturn(ORDER_ID);
        when(order.getBuyer()).thenReturn(buyer);
        Warehouse assignedWarehouse = Warehouse.builder().id(UUID.randomUUID()).build();
        when(order.getWarehouse()).thenReturn(assignedWarehouse);
        when(moderator.getRole()).thenReturn(com.rehome.rehome.entity.enums.Role.MODERATOR);
        when(moderator.getWarehouse()).thenReturn(assignedWarehouse);
        when(order.getSubtotal()).thenReturn(new BigDecimal("1000000"));

        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(buyer));
    }

    @ParameterizedTest
    @ValueSource(strings = {"detail", "reject", "inspect", "resolve", "mark-lost"})
    void anotherWarehouseCannotReadOrModifyReturnOrTransferMoney(String operation) {
        ReturnRequest item = givenReturnRequest(ReturnRequestStatus.INSPECTING);
        when(moderator.getWarehouse()).thenReturn(Warehouse.builder().id(UUID.randomUUID()).build());
        assertThatThrownBy(() -> {
            switch (operation) {
                case "detail" -> service.getDetailForModerator(moderator, RR_ID);
                case "reject" -> service.reject(moderator, RR_ID, rejectReq("Lý do"));
                case "inspect" -> service.startInspection(moderator, RR_ID, inspectReq("Kiểm tra", true, false, false));
                case "resolve" -> service.resolve(moderator, RR_ID, resolveReq("VALID", "RELIST", "Hợp lệ"));
                case "mark-lost" -> service.markLost(moderator, RR_ID, lostReq("Thất lạc"));
                default -> throw new AssertionError(operation);
            }
        }).isInstanceOf(ForbiddenException.class);
        assertThat(item.getStatus()).isEqualTo(ReturnRequestStatus.INSPECTING);
        assertThat(item.getResolvedAt()).isNull();
        verify(returnRequestRepository, never()).save(any());
        verifyNoInteractions(orderService, queueService, businessNotifications, auditLogger, returnRequestPhotoRepository);
    }

    // ------------------------------------------------------------------ helpers

    private ReturnRequest givenReturnRequest(ReturnRequestStatus status) {
        ReturnRequest rr = ReturnRequest.builder().order(order).status(status).build();
        ReflectionTestUtils.setField(rr, "id", RR_ID);
        when(returnRequestRepository.findById(RR_ID)).thenReturn(Optional.of(rr));
        when(returnRequestRepository.findByIdForUpdate(RR_ID)).thenReturn(Optional.of(rr));
        return rr;
    }

    private void givenOtherBuyerOwnsOrder() {
        Account other = mock(Account.class);
        when(other.getId()).thenReturn(UUID.randomUUID());
        when(order.getBuyer()).thenReturn(other);
    }

    private CreateReturnRequestRequest createReq(String orderId, String reason, List<String> photos) {
        CreateReturnRequestRequest req = mock(CreateReturnRequestRequest.class);
        when(req.getOrderId()).thenReturn(orderId);
        when(req.getReason()).thenReturn(reason);
        when(req.getPhotoUrls()).thenReturn(photos);
        return req;
    }

    private StartInspectionRequest inspectReq(String note, Boolean matches, Boolean degraded, Boolean counterfeit) {
        StartInspectionRequest req = mock(StartInspectionRequest.class);
        when(req.getConditionNote()).thenReturn(note);
        when(req.getMatchesOriginal()).thenReturn(matches);
        when(req.getDegraded()).thenReturn(degraded);
        when(req.getCounterfeitSuspected()).thenReturn(counterfeit);
        when(req.getEvidenceImageUrls()).thenReturn(List.of("https://img/1.jpg", "https://img/2.jpg"));
        return req;
    }

    private ResolveReturnRequestRequest resolveReq(String resolution, String action, String note) {
        ResolveReturnRequestRequest req = mock(ResolveReturnRequestRequest.class);
        when(req.getResolution()).thenReturn(resolution);
        when(req.getAction()).thenReturn(action);
        when(req.getResolutionNote()).thenReturn(note);
        return req;
    }

    private RejectReturnRequestRequest rejectReq(String reason) {
        RejectReturnRequestRequest req = mock(RejectReturnRequestRequest.class);
        when(req.getReason()).thenReturn(reason);
        return req;
    }

    private MarkLostRequest lostReq(String note) {
        MarkLostRequest req = mock(MarkLostRequest.class);
        when(req.getNote()).thenReturn(note);
        return req;
    }

    // Không cần biết tên enum của choice: lấy kiểu trả về của getChoice() rồi lấy hằng theo tên.
    @SuppressWarnings({"rawtypes", "unchecked"})
    private Object stubChoice(InvalidReturnChoiceRequest req, String constantName) throws Exception {
        Class<?> type = InvalidReturnChoiceRequest.class.getMethod("getChoice").getReturnType();
        Object constant = Enum.valueOf((Class) type, constantName);
        doReturn(constant).when(req).getChoice();
        return constant;
    }

    private OrderItem givenOrderItem() {
        OrderItem item = mock(OrderItem.class, RETURNS_DEEP_STUBS);
        when(item.getPriceAtOrder()).thenReturn(new BigDecimal("100000"));
        when(item.getCommissionRateApplied()).thenReturn(new BigDecimal("0.10"));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(ORDER_ID)).thenReturn(List.of(item));
        return item;
    }

    private GhnCreateOrderResponse ghnResponseWithCode(String code) {
        GhnCreateOrderResponse resp = mock(GhnCreateOrderResponse.class, RETURNS_DEEP_STUBS);
        when(resp.getData().getOrderCode()).thenReturn(code);
        return resp;
    }

    // ------------------------------------------------------------------ create

    @Nested
    class Create {

        private void givenReturnableOrder() {
            when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));
            when(order.getStatus()).thenReturn(OrderStatus.DELIVERED);
            when(order.getDeliveredAt()).thenReturn(Instant.now().minus(1, ChronoUnit.DAYS));
            when(returnRequestRepository.existsByOrder_IdAndStatusIn(eq(ORDER_ID), anyList())).thenReturn(false);
            when(returnRequestRepository.save(any(ReturnRequest.class))).thenAnswer(inv -> {
                ReturnRequest saved = inv.getArgument(0);
                ReflectionTestUtils.setField(saved, "id", RR_ID);
                return saved;
            });
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "   "})
        void blankOrderId_throwsBadRequest(String blank) {
            assertThatThrownBy(() -> service.create(EMAIL, createReq(blank, "reason", List.of("u"))))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("orderId");
        }

        @Test
        void nullOrderId_throwsBadRequest() {
            assertThatThrownBy(() -> service.create(EMAIL, createReq(null, "reason", List.of("u"))))
                    .isInstanceOf(BadRequestException.class);
        }

        @Test
        void blankReason_throwsBadRequest() {
            assertThatThrownBy(() -> service.create(EMAIL, createReq(ORDER_ID.toString(), " ", List.of("u"))))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("reason");
        }

        @Test
        void nullPhotos_throwsBadRequest() {
            assertThatThrownBy(() -> service.create(EMAIL, createReq(ORDER_ID.toString(), "r", null)))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("ảnh");
        }

        @Test
        void emptyPhotos_throwsBadRequest() {
            assertThatThrownBy(() -> service.create(EMAIL, createReq(ORDER_ID.toString(), "r", List.of())))
                    .isInstanceOf(BadRequestException.class);
        }

        @Test
        void accountNotFound_throwsIllegalArgument() {
            when(accountRepository.findByEmail("x@x.com")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.create("x@x.com", createReq(ORDER_ID.toString(), "r", List.of("u"))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Account");
        }

        @Test
        void orderIdNotUuid_throwsBadRequest() {
            assertThatThrownBy(() -> service.create(EMAIL, createReq("not-a-uuid", "r", List.of("u"))))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("không hợp lệ");
        }

        @Test
        void orderNotFound_throwsIllegalArgument() {
            when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.create(EMAIL, createReq(ORDER_ID.toString(), "r", List.of("u"))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("đơn hàng");
        }

        @Test
        void notOwner_throwsForbidden() {
            when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));
            givenOtherBuyerOwnsOrder();

            assertThatThrownBy(() -> service.create(EMAIL, createReq(ORDER_ID.toString(), "r", List.of("u"))))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void orderStatusNotReturnable_throwsConflict() {
            OrderStatus other = Arrays.stream(OrderStatus.values())
                    .filter(s -> s != OrderStatus.DELIVERED && s != OrderStatus.COMPLETED)
                    .findFirst().orElseThrow();
            when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));
            when(order.getStatus()).thenReturn(other);
            when(order.getDeliveredAt()).thenReturn(Instant.now());

            assertThatThrownBy(() -> service.create(EMAIL, createReq(ORDER_ID.toString(), "r", List.of("u"))))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("đã giao");
        }

        @Test
        void deliveredAtNull_throwsConflict() {
            when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));
            when(order.getStatus()).thenReturn(OrderStatus.DELIVERED);
            when(order.getDeliveredAt()).thenReturn(null);

            assertThatThrownBy(() -> service.create(EMAIL, createReq(ORDER_ID.toString(), "r", List.of("u"))))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        void windowExpired_throwsConflict() {
            when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));
            when(order.getStatus()).thenReturn(OrderStatus.DELIVERED);
            when(order.getDeliveredAt()).thenReturn(Instant.now().minus(10, ChronoUnit.DAYS));

            assertThatThrownBy(() -> service.create(EMAIL, createReq(ORDER_ID.toString(), "r", List.of("u"))))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("quá hạn");
        }

        @Test
        void openRequestExists_throwsConflict() {
            givenReturnableOrder();
            when(returnRequestRepository.existsByOrder_IdAndStatusIn(eq(ORDER_ID), anyList())).thenReturn(true);

            assertThatThrownBy(() -> service.create(EMAIL, createReq(ORDER_ID.toString(), "r", List.of("u"))))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("đang xử lý");
            verify(returnRequestRepository, never()).save(any());
        }

        @Test
        void delivered_success_savesRequestPhotosAndEnqueues() {
            givenReturnableOrder();
            List<String> urls = List.of("http://a/1.jpg", "http://a/2.jpg");

            ReturnRequestResponse res = service.create(EMAIL, createReq(ORDER_ID.toString(), "Hàng lỗi", urls));

            ArgumentCaptor<ReturnRequest> rrCaptor = ArgumentCaptor.forClass(ReturnRequest.class);
            verify(returnRequestRepository).save(rrCaptor.capture());
            ReturnRequest saved = rrCaptor.getValue();
            assertThat(saved.getStatus()).isEqualTo(ReturnRequestStatus.PENDING);
            assertThat(saved.getReason()).isEqualTo("Hàng lỗi");
            assertThat(saved.getHandoverDeadline()).isAfter(Instant.now());

            verify(queueService).enqueue(eq(QueueType.RETURN), eq(RR_ID.toString()), any());

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<ReturnRequestPhoto>> photoCaptor = ArgumentCaptor.forClass(List.class);
            verify(returnRequestPhotoRepository).saveAll(photoCaptor.capture());
            assertThat(photoCaptor.getValue()).hasSize(2);

            assertThat(res.getStatus()).isEqualTo("PENDING");
            assertThat(res.getPhotoUrls()).containsExactlyElementsOf(urls);
        }

        @Test
        void completedOrder_withinWindow_isAllowed() {
            givenReturnableOrder();
            when(order.getStatus()).thenReturn(OrderStatus.COMPLETED);

            ReturnRequestResponse res = service.create(EMAIL, createReq(ORDER_ID.toString(), "r", List.of("u")));

            assertThat(res.getStatus()).isEqualTo("PENDING");
        }
    }

    // ------------------------------------------------------------------ getMyReturnRequests / getMyReturnRequest

    @Nested
    class MyRequests {

        @Test
        void getMyReturnRequests_accountNotFound() {
            when(accountRepository.findByEmail("x@x.com")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getMyReturnRequests("x@x.com", 0, 10))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void getMyReturnRequests_success_clampsNegativePageAndZeroSize() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.PENDING);
            Page<ReturnRequest> page = new PageImpl<>(List.of(rr));
            when(returnRequestRepository.findByOrder_Buyer_IdOrderByCreatedAtDesc(eq(BUYER_ID), any(Pageable.class)))
                    .thenReturn(page);

            PageResponse<ReturnRequestResponse> res = service.getMyReturnRequests(EMAIL, -5, 0);

            assertThat(res).isNotNull();
            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(returnRequestRepository).findByOrder_Buyer_IdOrderByCreatedAtDesc(eq(BUYER_ID), captor.capture());
            assertThat(captor.getValue().getPageNumber()).isZero();
            assertThat(captor.getValue().getPageSize()).isEqualTo(1);
        }

        @Test
        void getMyReturnRequest_accountNotFound() {
            when(accountRepository.findByEmail("x@x.com")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getMyReturnRequest("x@x.com", RR_ID))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void getMyReturnRequest_notFound() {
            when(returnRequestRepository.findById(RR_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getMyReturnRequest(EMAIL, RR_ID))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("yêu cầu trả hàng");
        }

        @Test
        void getMyReturnRequest_notOwner_forbidden() {
            givenReturnRequest(ReturnRequestStatus.PENDING);
            givenOtherBuyerOwnsOrder();

            assertThatThrownBy(() -> service.getMyReturnRequest(EMAIL, RR_ID))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void getMyReturnRequest_success_includesPhotos() {
            givenReturnRequest(ReturnRequestStatus.PENDING);
            ReturnRequestPhoto photo = mock(ReturnRequestPhoto.class);
            when(photo.getImageUrl()).thenReturn("http://a/1.jpg");
            when(returnRequestPhotoRepository.findAllByReturnRequest_IdOrderByIdAsc(RR_ID))
                    .thenReturn(List.of(photo));

            ReturnRequestResponse res = service.getMyReturnRequest(EMAIL, RR_ID);

            assertThat(res.getId()).isEqualTo(RR_ID.toString());
            assertThat(res.getPhotoUrls()).containsExactly("http://a/1.jpg");
        }
    }

    // ------------------------------------------------------------------ moderator reads

    @Nested
    class ModeratorReads {

        private final List<ReturnRequestStatus> openStatuses = List.of(
                ReturnRequestStatus.PENDING,
                ReturnRequestStatus.APPROVED,
                ReturnRequestStatus.SHIPPED_BACK,
                ReturnRequestStatus.INSPECTING);

        private final Warehouse warehouse = Warehouse.builder().id(UUID.randomUUID()).build();
        private final Account moderator = Account.builder().id(UUID.randomUUID()).role(com.rehome.rehome.entity.enums.Role.MODERATOR).warehouse(warehouse).build();

        @Test
        void getQueue_noStatus_usesOpenStatuses() {
            when(returnRequestRepository.findByOrder_Warehouse_IdAndStatusInOrderByCreatedAtAsc(
                    any(UUID.class), anyList(), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of()));

            service.getQueue(moderator, null, 0, 10);

            verify(returnRequestRepository).findByOrder_Warehouse_IdAndStatusInOrderByCreatedAtAsc(
                    eq(warehouse.getId()), eq(openStatuses), any(Pageable.class));
        }

        @Test
        void getQueue_withStatus_filtersByThatStatus() {
            when(returnRequestRepository.findByOrder_Warehouse_IdAndStatusInOrderByCreatedAtAsc(
                    any(UUID.class), anyList(), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of()));

            service.getQueue(moderator, " approved ", 0, 10);

            verify(returnRequestRepository).findByOrder_Warehouse_IdAndStatusInOrderByCreatedAtAsc(
                    eq(warehouse.getId()), eq(List.of(ReturnRequestStatus.APPROVED)), any(Pageable.class));
        }

        @Test
        void getQueue_invalidStatus_throwsBadRequest() {
            assertThatThrownBy(() -> service.getQueue(moderator, "WHATEVER", 0, 10))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("status");
        }

        @Test
        void getQueue_clampsPaging() {
            when(returnRequestRepository.findByOrder_Warehouse_IdAndStatusInOrderByCreatedAtAsc(
                    any(UUID.class), anyList(), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of()));

            service.getQueue(moderator, "", -1, -1);

            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(returnRequestRepository).findByOrder_Warehouse_IdAndStatusInOrderByCreatedAtAsc(
                    eq(warehouse.getId()), anyList(), captor.capture());
            assertThat(captor.getValue().getPageNumber()).isZero();
            assertThat(captor.getValue().getPageSize()).isEqualTo(1);
        }

        @Test
        void getQueue_moderatorWithoutWarehouse_throwsForbidden() {
            Account noWarehouseModerator = Account.builder().id(UUID.randomUUID()).build();

            assertThatThrownBy(() -> service.getQueue(noWarehouseModerator, null, 0, 10))
                    .isInstanceOf(com.rehome.rehome.exception.AppException.class);

            verifyNoInteractions(returnRequestRepository);
        }

        @Test
        void getDetailForModerator_success() {
            when(order.getWarehouse()).thenReturn(warehouse);
            givenReturnRequest(ReturnRequestStatus.PENDING);
            when(order.getPackingPhotoUrls()).thenReturn(List.of("https://cdn.example.com/packed.jpg"));
            when(returnRequestPhotoRepository.findAllByReturnRequest_IdOrderByIdAsc(RR_ID))
                    .thenReturn(List.of(ReturnRequestPhoto.builder().imageUrl("https://cdn.example.com/returned.jpg").build()));

            ReturnRequestResponse res = service.getDetailForModerator(moderator, RR_ID);

            assertThat(res.getId()).isEqualTo(RR_ID.toString());
            assertThat(res.getStatus()).isEqualTo("PENDING");
            assertThat(res.getPackingPhotoUrls()).containsExactly("https://cdn.example.com/packed.jpg");
            assertThat(res.getPhotoUrls()).containsExactly("https://cdn.example.com/returned.jpg");
        }

        @Test
        void getDetailForModerator_splitsPhotosBySource_andExposesQueueItemId() {
            when(order.getWarehouse()).thenReturn(warehouse);
            givenReturnRequest(ReturnRequestStatus.INSPECTING);
            when(returnRequestPhotoRepository.findAllByReturnRequest_IdOrderByIdAsc(RR_ID)).thenReturn(List.of(
                    ReturnRequestPhoto.builder().imageUrl("https://cdn/buyer.jpg")
                            .source(com.rehome.rehome.entity.enums.ReturnPhotoSource.MEMBER).build(),
                    ReturnRequestPhoto.builder().imageUrl("https://cdn/mod-1.jpg")
                            .source(com.rehome.rehome.entity.enums.ReturnPhotoSource.MODERATOR).build(),
                    ReturnRequestPhoto.builder().imageUrl("https://cdn/mod-2.jpg")
                            .source(com.rehome.rehome.entity.enums.ReturnPhotoSource.MODERATOR).build()));
            when(queueService.findItemId(QueueType.RETURN, RR_ID.toString())).thenReturn(Optional.of("queue-item-1"));

            ReturnRequestResponse res = service.getDetailForModerator(moderator, RR_ID);

            assertThat(res.getPhotoUrls()).containsExactly("https://cdn/buyer.jpg");
            assertThat(res.getModeratorPhotoUrls()).containsExactly("https://cdn/mod-1.jpg", "https://cdn/mod-2.jpg");
            assertThat(res.getQueueItemId()).isEqualTo("queue-item-1");
        }

        @Test
        void getDetailForModerator_queueItemIdNull_whenNoLongerQueued() {
            when(order.getWarehouse()).thenReturn(warehouse);
            givenReturnRequest(ReturnRequestStatus.VALID);
            when(queueService.findItemId(QueueType.RETURN, RR_ID.toString())).thenReturn(Optional.empty());

            assertThat(service.getDetailForModerator(moderator, RR_ID).getQueueItemId()).isNull();
        }

        @Test
        void getDetailForModerator_notFound() {
            when(returnRequestRepository.findById(RR_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getDetailForModerator(moderator, RR_ID))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    // ------------------------------------------------------------------ approve

    @Nested
    class Approve {

        @Test
        void alreadyHasTrackingCode_returnsWithoutCallingGhn() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.APPROVED);
            rr.setGhnReturnTrackingCode("OLD-CODE");

            ReturnRequestResponse res = service.approve(RR_ID);

            assertThat(res.getGhnReturnTrackingCode()).isEqualTo("OLD-CODE");
            verifyNoInteractions(ghnApi);
            verify(returnRequestRepository, never()).save(any());
        }

        @Test
        void notPending_throwsConflict() {
            givenReturnRequest(ReturnRequestStatus.INSPECTING);

            assertThatThrownBy(() -> service.approve(RR_ID))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("chờ duyệt");
            verifyNoInteractions(ghnApi);
        }

        @Test
        void notFound_throwsIllegalArgument() {
            when(returnRequestRepository.findById(RR_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.approve(RR_ID)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void ghnThrows_wrapsIntoGhnException() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.PENDING);
            givenOrderItem();
            when(ghnApi.createOrder(anyString(), anyString(), any(GhnCreateOrderRequest.class)))
                    .thenThrow(new RuntimeException("boom"));

            assertThatThrownBy(() -> service.approve(RR_ID))
                    .isInstanceOf(GhnException.class)
                    .hasMessageContaining("GHN_ERROR");
            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.PENDING);
            verify(returnRequestRepository, never()).save(any());
        }

        @Test
        void ghnReturnsNull_throwsGhnException() {
            givenReturnRequest(ReturnRequestStatus.PENDING);
            givenOrderItem();
            when(ghnApi.createOrder(anyString(), anyString(), any(GhnCreateOrderRequest.class))).thenReturn(null);

            assertThatThrownBy(() -> service.approve(RR_ID)).isInstanceOf(GhnException.class);
        }

        @Test
        void ghnReturnsNullData_throwsGhnException() {
            givenReturnRequest(ReturnRequestStatus.PENDING);
            givenOrderItem();
            GhnCreateOrderResponse resp = mock(GhnCreateOrderResponse.class);
            when(resp.getData()).thenReturn(null);
            when(resp.getMessage()).thenReturn("error");
            when(ghnApi.createOrder(anyString(), anyString(), any(GhnCreateOrderRequest.class))).thenReturn(resp);

            assertThatThrownBy(() -> service.approve(RR_ID)).isInstanceOf(GhnException.class);
        }

        @Test
        void ghnReturnsBlankOrderCode_throwsGhnException() {
            givenReturnRequest(ReturnRequestStatus.PENDING);
            givenOrderItem();
            GhnCreateOrderResponse blankCodeResponse = ghnResponseWithCode(" ");
            when(ghnApi.createOrder(anyString(), anyString(), any(GhnCreateOrderRequest.class)))
                    .thenReturn(blankCodeResponse);

            assertThatThrownBy(() -> service.approve(RR_ID)).isInstanceOf(GhnException.class);
        }

        @Test
        void success_setsTrackingCodeStatusAndDeadline() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.PENDING);
            givenOrderItem();
            GhnCreateOrderResponse okResponse = ghnResponseWithCode("GHN123");
            when(ghnApi.createOrder(eq(TOKEN), eq(SHOP_ID), any(GhnCreateOrderRequest.class)))
                    .thenReturn(okResponse);

            ReturnRequestResponse res = service.approve(RR_ID);

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.APPROVED);
            assertThat(rr.getGhnReturnTrackingCode()).isEqualTo("GHN123");
            assertThat(rr.getHandoverDeadline()).isAfter(Instant.now().plus(2, ChronoUnit.DAYS));
            assertThat(res.getGhnReturnTrackingCode()).isEqualTo("GHN123");
            verify(returnRequestRepository).save(rr);

            ArgumentCaptor<GhnCreateOrderRequest> captor = ArgumentCaptor.forClass(GhnCreateOrderRequest.class);
            verify(ghnApi).createOrder(eq(TOKEN), eq(SHOP_ID), captor.capture());
            assertThat(captor.getValue().getClientOrderCode()).isEqualTo("RT-" + RR_ID);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void approveFallback_handlesExceptionOrMissingCode_andPersistsForRetry(boolean throwsError) {
        ReflectionTestUtils.setField(service, "ghnFallbackOnError", true);
        ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.PENDING);
        givenOrderItem();
        if (throwsError) {
            when(ghnApi.createOrder(anyString(), anyString(), any())).thenThrow(new RuntimeException("sandbox"));
        }
        var response = service.approve(RR_ID);
        assertThat(response.getStatus()).isEqualTo("APPROVED");
        assertThat(response.isGhnFallbackUsed()).isTrue();
        assertThat(response.getGhnReturnTrackingCode()).startsWith("LOCAL-RT-").hasSize(17);
        assertThat(rr.getHandoverDeadline()).isAfter(Instant.now());
        service.approve(RR_ID);
        verify(ghnApi).createOrder(anyString(), anyString(), any());
    }

    private Product givenSellerProduct() {
        OrderItem orderItem = givenOrderItem();
        Account seller = Account.builder().id(UUID.randomUUID()).build();
        Product product = Product.builder()
                .id("PROD-RETURN-ACTION")
                .name("Return action product")
                .member(seller)
                .warehouse(order.getWarehouse())
                .termStartedAt(Instant.now())
                .status(ProductStatus.RETURNED)
                .build();
        when(orderItem.getProduct()).thenReturn(product);
        return product;
    }

    @ParameterizedTest
    @ValueSource(strings = {"RETURN_TO_SELLER", "DISCARD", "return_to_seller", "BURN"})
    void applyItemAction_onlyRelistOrDegraded_otherActionsRejected400(String action) {
        ReturnRequest item = givenReturnRequest(ReturnRequestStatus.VALID);
        givenSellerProduct();

        assertThatThrownBy(() -> service.applyItemAction(moderator, RR_ID,
                new com.rehome.rehome.dto.request.ApplyReturnItemActionRequest(action)))
                .isInstanceOf(com.rehome.rehome.exception.AppException.class)
                .extracting(e -> ((com.rehome.rehome.exception.AppException) e).getErrorCode())
                .isEqualTo(com.rehome.rehome.exception.ErrorCode.RETURN_ITEM_ACTION_NOT_SUPPORTED);

        assertThat(item.getItemAction()).isNull();
        verifyNoInteractions(orderService, degradedItemCaseService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"RETURN_TO_SELLER", "DISCARD", "DEGRADED"})
    void resolveValid_unsupportedInlineAction_rejectedBeforeRefund(String action) {
        ReturnRequest item = givenReturnRequest(ReturnRequestStatus.INSPECTING);
        item.setDegraded(false);
        givenSellerProduct();

        assertThatThrownBy(() -> service.resolve(moderator, RR_ID, resolveReq("VALID", action, "Hợp lệ")))
                .isInstanceOf(com.rehome.rehome.exception.AppException.class)
                .extracting(e -> ((com.rehome.rehome.exception.AppException) e).getErrorCode())
                .isEqualTo(com.rehome.rehome.exception.ErrorCode.RETURN_ITEM_ACTION_NOT_SUPPORTED);

        assertThat(item.getStatus()).isEqualTo(ReturnRequestStatus.INSPECTING);
        verifyNoInteractions(orderService, degradedItemCaseService);
    }

    @Test
    void applyItemAction_relist_doesNotNotifySeller() {
        givenReturnRequest(ReturnRequestStatus.VALID);
        givenSellerProduct();

        service.applyItemAction(moderator, RR_ID,
                new com.rehome.rehome.dto.request.ApplyReturnItemActionRequest("RELIST"));

        verify(businessNotifications, never()).product(any(), any(), anyString(), anyString());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "RELIST, VALID, true", "RELIST, INVALID, false"})
    void resolve_actionIgnoredWhenDegradedOrInvalid(String action, String resolution, boolean degraded) {
        ReturnRequest item = givenReturnRequest(ReturnRequestStatus.INSPECTING);
        item.setDegraded(degraded);
        givenSellerProduct();
        when(degradedItemCaseRepository.save(any(DegradedItemCase.class))).thenAnswer(inv -> {
            DegradedItemCase saved = inv.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });

        service.resolve(moderator, RR_ID, resolveReq(resolution, action, "Test"));

        assertThat(item.getItemAction()).isNull();
        verify(orderService, never()).applyReturnedItemAction(any(), any());
    }

    @Test
    void applyItemAction_onlyAfterValid_andOnlyOnce_withoutRefundingAgain() {
        ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.VALID);
        UUID warehouseId = UUID.randomUUID();
        Account actor = Account.builder().id(UUID.randomUUID()).role(com.rehome.rehome.entity.enums.Role.MODERATOR)
                .warehouse(Warehouse.builder().id(warehouseId).build()).build();
        when(order.getWarehouse()).thenReturn(actor.getWarehouse());
        var request = new com.rehome.rehome.dto.request.ApplyReturnItemActionRequest("RELIST");
        assertThat(service.applyItemAction(actor, RR_ID, request).getItemAction()).isEqualTo("RELIST");
        verify(orderService).applyReturnedItemAction(ORDER_ID, ReturnedItemAction.RELIST);
        verify(orderService, never()).refundOrderForReturn(any(), any());
        assertThatThrownBy(() -> service.applyItemAction(actor, RR_ID, request)).isInstanceOf(ConflictException.class);
        rr.setItemAction(null);
        rr.setDegraded(true);
        when(degradedItemCaseRepository.findFirstByReturnRequest_IdOrderByCreatedAtDesc(RR_ID))
                .thenReturn(Optional.of(DegradedItemCase.builder().id(UUID.randomUUID()).build()));
        assertThatThrownBy(() -> service.applyItemAction(actor, RR_ID, request)).isInstanceOf(ConflictException.class)
                .hasMessageContaining("compensation workflow");
        when(degradedItemCaseRepository.findFirstByReturnRequest_IdOrderByCreatedAtDesc(RR_ID)).thenReturn(Optional.empty());
        rr.setDegraded(false);
        rr.setStatus(ReturnRequestStatus.INSPECTING);
        assertThatThrownBy(() -> service.applyItemAction(actor, RR_ID, request)).isInstanceOf(ConflictException.class);
    }

    @Test
    void returnMutation_rejectsModeratorFromAnotherWarehouse() {
        givenReturnRequest(ReturnRequestStatus.VALID);
        Account actor = Account.builder().role(com.rehome.rehome.entity.enums.Role.MODERATOR)
                .warehouse(Warehouse.builder().id(UUID.randomUUID()).build()).build();
        when(order.getWarehouse()).thenReturn(Warehouse.builder().id(UUID.randomUUID()).build());
        assertThatThrownBy(() -> service.applyItemAction(actor, RR_ID,
                new com.rehome.rehome.dto.request.ApplyReturnItemActionRequest("DISCARD"))).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.approve(actor, RR_ID)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(ghnApi, orderService);
    }

    // ------------------------------------------------------------------ reject

    @Nested
    class Reject {

        @Test
        void nullRequest_throwsBadRequest() {
            assertThatThrownBy(() -> service.reject(moderator, RR_ID, null)).isInstanceOf(BadRequestException.class);
        }

        @Test
        void blankReason_throwsBadRequest() {
            assertThatThrownBy(() -> service.reject(moderator, RR_ID, rejectReq("  ")))
                    .isInstanceOf(BadRequestException.class);
        }

        @Test
        void notPending_throwsConflict() {
            givenReturnRequest(ReturnRequestStatus.APPROVED);

            assertThatThrownBy(() -> service.reject(moderator, RR_ID, rejectReq("no")))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        void withinWindow_cancelsWithoutPayout() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.PENDING);
            when(order.getAutoCompleteDeadline()).thenReturn(Instant.now().plus(1, ChronoUnit.DAYS));

            ReturnRequestResponse res = service.reject(moderator, RR_ID, rejectReq("Không đủ bằng chứng"));

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.CANCELLED);
            assertThat(rr.getResolutionNote()).isEqualTo("Không đủ bằng chứng");
            assertThat(rr.getResolvedAt()).isNotNull();
            assertThat(res.getStatus()).isEqualTo("CANCELLED");
            verify(queueService).dequeue(QueueType.RETURN, RR_ID.toString());
            verify(orderService, never()).payoutOrder(any(), anyString());
        }

        @Test
        void afterWindow_payoutImmediately() {
            givenReturnRequest(ReturnRequestStatus.PENDING);
            when(order.getAutoCompleteDeadline()).thenReturn(Instant.now().minus(1, ChronoUnit.HOURS));

            service.reject(moderator, RR_ID, rejectReq("no"));

            verify(orderService).payoutOrder(eq(ORDER_ID), anyString());
        }

        @Test
        void afterWindow_reloadsAfterPayout_soResponseDoesNotTouchDetachedOrder() {
            givenReturnRequest(ReturnRequestStatus.PENDING);
            when(order.getAutoCompleteDeadline()).thenReturn(Instant.now().minus(1, ChronoUnit.HOURS));
            when(order.getPackingPhotoUrls()).thenThrow(
                    new org.hibernate.LazyInitializationException("could not initialize proxy - no Session"));
            Order reloadedOrder = mock(Order.class);
            when(reloadedOrder.getId()).thenReturn(ORDER_ID);
            when(reloadedOrder.getBuyer()).thenReturn(buyer);
            ReturnRequest reloaded = ReturnRequest.builder()
                    .order(reloadedOrder).status(ReturnRequestStatus.CANCELLED).build();
            ReflectionTestUtils.setField(reloaded, "id", RR_ID);
            org.mockito.Mockito.doAnswer(inv -> {
                when(returnRequestRepository.findById(RR_ID)).thenReturn(Optional.of(reloaded));
                return null;
            }).when(orderService).payoutOrder(eq(ORDER_ID), anyString());

            ReturnRequestResponse res = service.reject(moderator, RR_ID, rejectReq("no"));

            assertThat(res.getStatus()).isEqualTo("CANCELLED");
            assertThat(res.getPackingPhotoUrls()).isEmpty();
        }

        @Test
        void autoCompleteDeadlineNull_noPayout() {
            givenReturnRequest(ReturnRequestStatus.PENDING);
            when(order.getAutoCompleteDeadline()).thenReturn(null);

            service.reject(moderator, RR_ID, rejectReq("no"));

            verify(orderService, never()).payoutOrder(any(), anyString());
        }
    }

    // ------------------------------------------------------------------ confirmHandover

    @Nested
    class ConfirmHandover {

        @Test
        void accountNotFound() {
            when(accountRepository.findByEmail("x@x.com")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.confirmHandover("x@x.com", RR_ID))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void notOwner_forbidden() {
            givenReturnRequest(ReturnRequestStatus.APPROVED);
            givenOtherBuyerOwnsOrder();

            assertThatThrownBy(() -> service.confirmHandover(EMAIL, RR_ID))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void alreadyShippedBack_returnsIdempotently() {
            givenReturnRequest(ReturnRequestStatus.SHIPPED_BACK);

            ReturnRequestResponse res = service.confirmHandover(EMAIL, RR_ID);

            assertThat(res.getStatus()).isEqualTo("SHIPPED_BACK");
            verify(returnRequestRepository, never()).save(any());
        }

        @Test
        void notApproved_throwsConflict() {
            givenReturnRequest(ReturnRequestStatus.PENDING);

            assertThatThrownBy(() -> service.confirmHandover(EMAIL, RR_ID))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("chưa được duyệt");
        }

        @Test
        void deadlinePassed_cancelsAndThrows_withPayoutWhenWindowPassed() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.APPROVED);
            rr.setHandoverDeadline(Instant.now().minus(1, ChronoUnit.HOURS));
            when(order.getAutoCompleteDeadline()).thenReturn(Instant.now().minus(1, ChronoUnit.DAYS));

            assertThatThrownBy(() -> service.confirmHandover(EMAIL, RR_ID))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("quá hạn bàn giao");

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.CANCELLED);
            assertThat(rr.getResolvedAt()).isNotNull();
            verify(returnRequestRepository).save(rr);
            verify(orderService).payoutOrder(eq(ORDER_ID), anyString());
        }

        @Test
        void deadlinePassed_noPayoutWhenStillInReturnWindow() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.APPROVED);
            rr.setHandoverDeadline(Instant.now().minus(1, ChronoUnit.HOURS));
            when(order.getAutoCompleteDeadline()).thenReturn(Instant.now().plus(1, ChronoUnit.DAYS));

            assertThatThrownBy(() -> service.confirmHandover(EMAIL, RR_ID))
                    .isInstanceOf(ConflictException.class);

            verify(orderService, never()).payoutOrder(any(), anyString());
        }

        @Test
        void success_setsShippedBack() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.APPROVED);
            rr.setHandoverDeadline(Instant.now().plus(1, ChronoUnit.DAYS));

            ReturnRequestResponse res = service.confirmHandover(EMAIL, RR_ID);

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.SHIPPED_BACK);
            assertThat(res.getStatus()).isEqualTo("SHIPPED_BACK");
            verify(returnRequestRepository).save(rr);
        }

        @Test
        void success_whenDeadlineNull() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.APPROVED);
            rr.setHandoverDeadline(null);

            service.confirmHandover(EMAIL, RR_ID);

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.SHIPPED_BACK);
        }
    }

    // ------------------------------------------------------------------ startInspection

    @Nested
    class StartInspection {

        @Test
        void nullRequest_throwsBadRequest() {
            assertThatThrownBy(() -> service.startInspection(moderator, RR_ID, null))
                    .isInstanceOf(BadRequestException.class);
        }

        @Test
        void blankNote_throwsBadRequest() {
            assertThatThrownBy(() -> service.startInspection(moderator, RR_ID, inspectReq(" ", true, false, false)))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("conditionNote");
        }

        @Test
        void wrongStatus_throwsConflict() {
            givenReturnRequest(ReturnRequestStatus.APPROVED);

            assertThatThrownBy(() -> service.startInspection(moderator, RR_ID, inspectReq("ok", true, false, false)))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("bàn giao");
        }

        @Test
        void fromShippedBack_movesToInspecting_andStoresFields() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.SHIPPED_BACK);

            ReturnRequestResponse res = service.startInspection(moderator, RR_ID, inspectReq("Trầy xước", true, true, true));

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.INSPECTING);
            assertThat(rr.getMatchesOriginal()).isTrue();
            assertThat(rr.getDegraded()).isTrue();
            assertThat(rr.getCounterfeitSuspected()).isTrue();
            assertThat(rr.getConditionNote()).isEqualTo("Trầy xước");
            assertThat(res.getStatus()).isEqualTo("INSPECTING");
            verify(returnRequestRepository).save(rr);
        }

        @Test
        void fromInspecting_isAllowed_andNullCounterfeitBecomesFalse() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INSPECTING);

            service.startInspection(moderator, RR_ID, inspectReq("Còn mới", true, false, null));

            assertThat(rr.getCounterfeitSuspected()).isFalse();
            assertThat(rr.getDegraded()).isFalse();
        }

        @Test
        void notFound() {
            when(returnRequestRepository.findById(RR_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.startInspection(moderator, RR_ID, inspectReq("ok", true, false, false)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    // ------------------------------------------------------------------ resolve

    @Nested
    class Resolve {

        @Test
        void nullRequest_throwsBadRequest() {
            assertThatThrownBy(() -> service.resolve(moderator, RR_ID, null))
                    .isInstanceOf(BadRequestException.class);
        }

        @Test
        void blankResolution_throwsBadRequest() {
            assertThatThrownBy(() -> service.resolve(moderator, RR_ID, resolveReq(" ", "RELIST", "n")))
                    .isInstanceOf(BadRequestException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"FOO", "PENDING", "LOST"})
        void invalidResolution_throwsBadRequest(String value) {
            assertThatThrownBy(() -> service.resolve(moderator, RR_ID, resolveReq(value, "RELIST", "n")))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("VALID hoặc INVALID");
        }

        @Test
        void notFound() {
            when(returnRequestRepository.findById(RR_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.resolve(moderator, RR_ID, resolveReq("VALID", "RELIST", "n")))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void notInspecting_throwsConflict() {
            givenReturnRequest(ReturnRequestStatus.SHIPPED_BACK);

            assertThatThrownBy(() -> service.resolve(moderator, RR_ID, resolveReq("VALID", "RELIST", "n")))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Chưa kiểm tra");
        }

        @Test
        void valid_notDegraded_withoutAction_refundsBeforeItemDecision() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INSPECTING);
            rr.setDegraded(false);
            var response = service.resolve(moderator, RR_ID, resolveReq("VALID", null, "ok"));
            assertThat(response.getStatus()).isEqualTo("VALID");
            assertThat(rr.getResolvedAt()).isNotNull();
            assertThat(rr.getItemAction()).isNull();
            verify(orderService).refundOrderForReturn(eq(ORDER_ID), anyString());
            verify(orderService, never()).applyReturnedItemAction(any(), any());
            verify(businessNotifications).returned(eq(rr), eq(com.rehome.rehome.entity.enums.NotificationType.WALLET_EVENT), anyString(), anyString());
        }

        @Test
        void valid_notDegraded_invalidAction_throwsBadRequest() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INSPECTING);
            rr.setDegraded(false);

            assertThatThrownBy(() -> service.resolve(moderator, RR_ID, resolveReq("VALID", "BURN", "n")))
                    .isInstanceOf(com.rehome.rehome.exception.AppException.class)
                    .extracting(e -> ((com.rehome.rehome.exception.AppException) e).getErrorCode())
                    .isEqualTo(com.rehome.rehome.exception.ErrorCode.RETURN_ITEM_ACTION_NOT_SUPPORTED);
        }

        @Test
        void valid_notDegraded_success_refundsAndAppliesAction() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INSPECTING);
            rr.setDegraded(false);

            ReturnRequestResponse res = service.resolve(moderator, RR_ID, resolveReq(" valid ", "relist", "Hợp lệ"));

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.VALID);
            assertThat(rr.getItemAction()).isEqualTo(ReturnedItemAction.RELIST);
            assertThat(rr.getResolutionNote()).isEqualTo("Hợp lệ");
            assertThat(rr.getResolvedAt()).isNotNull();
            assertThat(res.getStatus()).isEqualTo("VALID");

            verify(queueService).dequeue(QueueType.RETURN, RR_ID.toString());
            verify(orderService).refundOrderForReturn(eq(ORDER_ID), anyString());
            verify(orderService).applyReturnedItemAction(ORDER_ID, ReturnedItemAction.RELIST);
            verify(degradedItemCaseRepository, never()).save(any());
        }

        @Test
        void valid_degradedNullFlag_treatedAsNotDegraded() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INSPECTING);
            rr.setDegraded(null);

            service.resolve(moderator, RR_ID, resolveReq("VALID", "RELIST", "n"));

            verify(orderService).applyReturnedItemAction(ORDER_ID, ReturnedItemAction.RELIST);
        }

        @Test
        void valid_degradedInspectionFlag_doesNotAutoOpenCase_waitsForItemAction() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INSPECTING);
            rr.setDegraded(true);
            givenOrderItem();

            service.resolve(moderator, RR_ID, resolveReq("VALID", null, "Xuống cấp"));

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.VALID);
            assertThat(rr.getItemAction()).isNull();
            verify(orderService).refundOrderForReturn(eq(ORDER_ID), anyString());
            verify(orderService, never()).applyReturnedItemAction(any(), any());
            verifyNoInteractions(degradedItemCaseService);
            verify(degradedItemCaseRepository, never()).save(any());
        }

        @Test
        void invalid_setsPickupDeadline_paysOutAndKeepsOpen() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INSPECTING);

            ReturnRequestResponse res = service.resolve(moderator, RR_ID, resolveReq("INVALID", null, "Hàng giả"));

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.INVALID);
            assertThat(rr.getResolvedAt()).isNull();
            assertThat(rr.getResolutionNote()).isEqualTo("Hàng giả");
            assertThat(rr.getPickupDeadline()).isAfter(Instant.now().plus(6, ChronoUnit.DAYS));
            assertThat(res.getStatus()).isEqualTo("INVALID");

            verify(queueService).dequeue(QueueType.RETURN, RR_ID.toString());
            verify(orderService).payoutOrder(eq(ORDER_ID), anyString());
            verify(orderService, never()).refundOrderForReturn(any(), anyString());
            verify(orderService, never()).applyReturnedItemAction(any(), any());
        }

        /**
         * B44: payoutOrder → awardForOrder → MemberProfileRepository.addPoints (clearAutomatically) xoá
         * persistence context, Order đang giữ bị detach và đọc packingPhotoUrls (lazy) ném
         * LazyInitializationException → HTTP 500. resolve phải nạp lại ReturnRequest sau payout.
         */
        @Test
        void invalid_reloadsReturnRequestAfterPayout_andReturnsPackingPhotos() {
            givenReturnRequest(ReturnRequestStatus.INSPECTING);
            // Order cũ đã bị detach sau payout: đọc collection lazy là nổ.
            when(order.getPackingPhotoUrls()).thenThrow(
                    new org.hibernate.LazyInitializationException("could not initialize proxy - no Session"));

            Order reloadedOrder = mock(Order.class);
            when(reloadedOrder.getId()).thenReturn(ORDER_ID);
            when(reloadedOrder.getBuyer()).thenReturn(buyer);
            when(reloadedOrder.getPackingPhotoUrls()).thenReturn(List.of("https://cdn.example.com/packed.jpg"));
            ReturnRequest reloaded = ReturnRequest.builder().order(reloadedOrder).build();
            ReflectionTestUtils.setField(reloaded, "id", RR_ID);
            org.mockito.Mockito.doAnswer(inv -> {
                reloaded.setStatus(ReturnRequestStatus.INVALID);
                reloaded.setPickupDeadline(Instant.now().plus(7, ChronoUnit.DAYS));
                reloaded.setResolutionNote("Hàng giả");
                when(returnRequestRepository.findById(RR_ID)).thenReturn(Optional.of(reloaded));
                return null;
            }).when(orderService).payoutOrder(eq(ORDER_ID), anyString());

            ReturnRequestResponse res = service.resolve(moderator, RR_ID, resolveReq("INVALID", null, "Hàng giả"));

            assertThat(res.getStatus()).isEqualTo("INVALID");
            assertThat(res.getPackingPhotoUrls()).containsExactly("https://cdn.example.com/packed.jpg");
            assertThat(res.getPickupDeadline()).isNotNull();
            var inOrder = org.mockito.Mockito.inOrder(orderService, returnRequestRepository);
            inOrder.verify(orderService).payoutOrder(eq(ORDER_ID), anyString());
            inOrder.verify(returnRequestRepository).findById(RR_ID);
        }
    }

    // ------------------------------------------------------------------ chooseInvalidReturn

    @Nested
    class ChooseInvalidReturn {

        @Test
        void nullRequest_throwsBadRequest() {
            assertThatThrownBy(() -> service.chooseInvalidReturn(EMAIL, RR_ID, null))
                    .isInstanceOf(BadRequestException.class);
        }

        @Test
        void nullChoice_throwsBadRequest() {
            InvalidReturnChoiceRequest req = mock(InvalidReturnChoiceRequest.class);
            when(req.getChoice()).thenReturn(null);

            assertThatThrownBy(() -> service.chooseInvalidReturn(EMAIL, RR_ID, req))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("choice");
        }

        @Test
        void accountNotFound() throws Exception {
            InvalidReturnChoiceRequest req = mock(InvalidReturnChoiceRequest.class);
            stubChoice(req, "SHIP_BACK");
            when(accountRepository.findByEmail("x@x.com")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.chooseInvalidReturn("x@x.com", RR_ID, req))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void notOwner_forbidden() throws Exception {
            InvalidReturnChoiceRequest req = mock(InvalidReturnChoiceRequest.class);
            stubChoice(req, "SHIP_BACK");
            givenReturnRequest(ReturnRequestStatus.INVALID);
            givenOtherBuyerOwnsOrder();

            assertThatThrownBy(() -> service.chooseInvalidReturn(EMAIL, RR_ID, req))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void notInvalid_throwsConflict() throws Exception {
            InvalidReturnChoiceRequest req = mock(InvalidReturnChoiceRequest.class);
            stubChoice(req, "SHIP_BACK");
            givenReturnRequest(ReturnRequestStatus.INSPECTING);

            assertThatThrownBy(() -> service.chooseInvalidReturn(EMAIL, RR_ID, req))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("không hợp lệ");
        }

        @Test
        void pickupExpired_throwsConflict() throws Exception {
            InvalidReturnChoiceRequest req = mock(InvalidReturnChoiceRequest.class);
            stubChoice(req, "SHIP_BACK");
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INVALID);
            rr.setPickupDeadline(Instant.now().minus(1, ChronoUnit.HOURS));

            assertThatThrownBy(() -> service.chooseInvalidReturn(EMAIL, RR_ID, req))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("quá hạn");
            verify(returnRequestRepository, never()).save(any());
        }

        @Test
        void success_storesChoice() throws Exception {
            InvalidReturnChoiceRequest req = mock(InvalidReturnChoiceRequest.class);
            Object choice = stubChoice(req, "WAREHOUSE_PICKUP");
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INVALID);
            rr.setPickupDeadline(Instant.now().plus(2, ChronoUnit.DAYS));

            ReturnRequestResponse res = service.chooseInvalidReturn(EMAIL, RR_ID, req);

            assertThat(rr.getInvalidReturnChoice()).isEqualTo(choice);
            assertThat(res.getInvalidReturnChoice()).isEqualTo("WAREHOUSE_PICKUP");
            verify(returnRequestRepository).save(rr);
        }

        @Test
        void success_whenPickupDeadlineNull() throws Exception {
            InvalidReturnChoiceRequest req = mock(InvalidReturnChoiceRequest.class);
            Object choice = stubChoice(req, "WAREHOUSE_PICKUP");
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INVALID);
            rr.setPickupDeadline(null);

            service.chooseInvalidReturn(EMAIL, RR_ID, req);

            assertThat(rr.getInvalidReturnChoice()).isEqualTo(choice);
        }

        @Test
        void shipBack_missingAddressId_throwsBadRequest() throws Exception {
            InvalidReturnChoiceRequest req = mock(InvalidReturnChoiceRequest.class);
            stubChoice(req, "SHIP_BACK");
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INVALID);
            rr.setPickupDeadline(Instant.now().plus(2, ChronoUnit.DAYS));

            assertThatThrownBy(() -> service.chooseInvalidReturn(EMAIL, RR_ID, req))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("addressId");
            verify(returnRequestRepository, never()).save(any());
        }

        @Test
        void shipBack_addressNotOwned_throwsNotFound() throws Exception {
            UUID addrId = UUID.randomUUID();
            Account other = mock(Account.class);
            when(other.getId()).thenReturn(UUID.randomUUID());
            com.rehome.rehome.entity.marketplace.ShippingAddress addr =
                    com.rehome.rehome.entity.marketplace.ShippingAddress.builder().id(addrId).member(other).build();
            when(shippingAddressRepository.findById(addrId)).thenReturn(Optional.of(addr));

            InvalidReturnChoiceRequest req = new InvalidReturnChoiceRequest(
                    com.rehome.rehome.entity.enums.InvalidReturnChoice.SHIP_BACK, addrId);
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INVALID);
            rr.setPickupDeadline(Instant.now().plus(2, ChronoUnit.DAYS));

            assertThatThrownBy(() -> service.chooseInvalidReturn(EMAIL, RR_ID, req))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void shipBack_success_calculatesFeeSnapshotsAddressAndSetsAwaitingPayment() {
            UUID addrId = UUID.randomUUID();
            com.rehome.rehome.entity.marketplace.ShippingAddress addr =
                    com.rehome.rehome.entity.marketplace.ShippingAddress.builder()
                            .id(addrId)
                            .member(buyer)
                            .recipientName("Nguyễn Văn A")
                            .phone("0901234567")
                            .addressDetail("12 Lê Lợi")
                            .wardName("Phường Bến Nghé")
                            .provinceName("Hồ Chí Minh")
                            .build();
            when(shippingAddressRepository.findById(addrId)).thenReturn(Optional.of(addr));
            when(ghnShippingFeeCalculator.calculate(any(), eq(addr)))
                    .thenReturn(new BigDecimal("32000"));
            when(systemConfigReader.getInt(eq(SystemConfigKeys.RETURN_SHIP_BACK_FEE_DEADLINE_MINUTES), anyInt()))
                    .thenReturn(30);

            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INVALID);
            rr.setPickupDeadline(Instant.now().plus(5, ChronoUnit.DAYS));

            Instant before = Instant.now();
            ReturnRequestResponse res = service.chooseInvalidReturn(
                    EMAIL, RR_ID, new InvalidReturnChoiceRequest(
                            com.rehome.rehome.entity.enums.InvalidReturnChoice.SHIP_BACK, addrId));

            assertThat(rr.getInvalidReturnChoice()).isEqualTo(com.rehome.rehome.entity.enums.InvalidReturnChoice.SHIP_BACK);
            assertThat(rr.getShipBackStatus()).isEqualTo(com.rehome.rehome.entity.enums.ShipBackStatus.AWAITING_PAYMENT);
            assertThat(rr.getShipBackFee()).isEqualByComparingTo("32000");
            assertThat(rr.getShipBackFeeDeadline()).isAfterOrEqualTo(before.plus(29, ChronoUnit.MINUTES));
            assertThat(rr.getShipBackAddressId()).isEqualTo(addrId);
            assertThat(res.getShipBackStatus()).isEqualTo("AWAITING_PAYMENT");
            assertThat(res.getShipBackFee()).isEqualByComparingTo("32000");
            assertThat(res.getShipBackRecipientName()).isEqualTo("Nguyễn Văn A");
            assertThat(res.getShipBackPhone()).isEqualTo("0901234567");
            assertThat(res.getShipBackAddressDetail()).isEqualTo("12 Lê Lợi");
        }

        @ParameterizedTest
        @ValueSource(strings = {"PAID", "SHIPPING"})
        void inProgressShipBack_cannotChangeChoice(String shipBackStatus) {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INVALID);
            rr.setPickupDeadline(Instant.now().plus(5, ChronoUnit.DAYS));
            rr.setShipBackStatus(com.rehome.rehome.entity.enums.ShipBackStatus.valueOf(shipBackStatus));

            assertThatThrownBy(() -> service.chooseInvalidReturn(
                    EMAIL, RR_ID, new InvalidReturnChoiceRequest(
                            com.rehome.rehome.entity.enums.InvalidReturnChoice.WAREHOUSE_PICKUP)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("code")
                    .isEqualTo("RETURN_SHIP_BACK_IN_PROGRESS");
        }

        @Test
        void failedShipBack_cannotChooseShipBackAgain() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INVALID);
            rr.setPickupDeadline(Instant.now().plus(7, ChronoUnit.DAYS));
            rr.setShipBackStatus(com.rehome.rehome.entity.enums.ShipBackStatus.FAILED);

            assertThatThrownBy(() -> service.chooseInvalidReturn(
                    EMAIL, RR_ID, new InvalidReturnChoiceRequest(
                            com.rehome.rehome.entity.enums.InvalidReturnChoice.SHIP_BACK, UUID.randomUUID())))
                    .isInstanceOf(ConflictException.class)
                    .extracting("code")
                    .isEqualTo("RETURN_SHIP_BACK_NOT_ALLOWED");
        }

        @Test
        void getShipBackQuote_successAndErrors() {
            ReturnRequest notInvalid = givenReturnRequest(ReturnRequestStatus.INSPECTING);
            assertThatThrownBy(() -> service.getShipBackQuote(EMAIL, RR_ID, UUID.randomUUID()))
                    .isInstanceOf(ConflictException.class)
                    .extracting("code")
                    .isEqualTo("RETURN_NOT_INVALID");

            notInvalid.setStatus(ReturnRequestStatus.INVALID);
            notInvalid.setPickupDeadline(Instant.now().minusSeconds(60));
            assertThatThrownBy(() -> service.getShipBackQuote(EMAIL, RR_ID, UUID.randomUUID()))
                    .isInstanceOf(ConflictException.class)
                    .extracting("code")
                    .isEqualTo("RETURN_PICKUP_EXPIRED");

            notInvalid.setPickupDeadline(Instant.now().plus(5, ChronoUnit.DAYS));
            UUID addrId = UUID.randomUUID();
            when(shippingAddressRepository.findById(addrId)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.getShipBackQuote(EMAIL, RR_ID, addrId))
                    .isInstanceOf(IllegalArgumentException.class);

            Warehouse wh = Warehouse.builder().id(UUID.randomUUID()).name("Kho Q7").build();
            when(order.getWarehouse()).thenReturn(wh);
            com.rehome.rehome.entity.marketplace.ShippingAddress addr =
                    com.rehome.rehome.entity.marketplace.ShippingAddress.builder()
                            .id(addrId).member(buyer).recipientName("Lê B").phone("0988888888")
                            .addressDetail("99 Trần Hưng Đạo").wardName("Phường Cầu Ông Lãnh").provinceName("Hồ Chí Minh")
                            .build();
            when(shippingAddressRepository.findById(addrId)).thenReturn(Optional.of(addr));
            when(ghnShippingFeeCalculator.calculate(wh, addr))
                    .thenReturn(new BigDecimal("25000"));

            var quote = service.getShipBackQuote(EMAIL, RR_ID, addrId);
            assertThat(quote.getFee()).isEqualByComparingTo("25000");
            assertThat(quote.getWarehouseName()).isEqualTo("Kho Q7");
            assertThat(quote.getRecipientName()).isEqualTo("Lê B");
        }
    }

    // ------------------------------------------------------------------ applyGhnReturnStatus

    @Nested
    class ApplyGhnReturnStatus {

        private static final String CODE = "GHN-RT-1";

        private ReturnRequest givenByTrackingCode(ReturnRequestStatus status) {
            ReturnRequest rr = givenReturnRequest(status);
            when(returnRequestRepository.findByGhnReturnTrackingCode(CODE)).thenReturn(Optional.of(rr));
            return rr;
        }

        @Test
        void unknownTrackingCode_returnsFalse() {
            when(returnRequestRepository.findByGhnReturnTrackingCode("nope")).thenReturn(Optional.empty());

            assertThat(service.applyGhnReturnStatus("nope", "picked", null)).isFalse();
        }

        @Test
        void picked_whenApproved_movesToShippedBack() {
            ReturnRequest rr = givenByTrackingCode(ReturnRequestStatus.APPROVED);

            assertThat(service.applyGhnReturnStatus(CODE, "PICKED", null)).isTrue();

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.SHIPPED_BACK);
            verify(returnRequestRepository).save(rr);
        }

        @Test
        void picked_whenNotApproved_noChange() {
            ReturnRequest rr = givenByTrackingCode(ReturnRequestStatus.INSPECTING);

            assertThat(service.applyGhnReturnStatus(CODE, "picked", null)).isTrue();

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.INSPECTING);
            verify(returnRequestRepository, never()).save(any());
        }

        @Test
        void delivered_whenShippedBack_movesToInspecting() {
            ReturnRequest rr = givenByTrackingCode(ReturnRequestStatus.SHIPPED_BACK);

            assertThat(service.applyGhnReturnStatus(CODE, "delivered", null)).isTrue();

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.INSPECTING);
            verify(returnRequestRepository).save(rr);
        }

        @Test
        void delivered_whenNotShippedBack_noChange() {
            ReturnRequest rr = givenByTrackingCode(ReturnRequestStatus.APPROVED);

            service.applyGhnReturnStatus(CODE, "delivered", null);

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.APPROVED);
            verify(returnRequestRepository, never()).save(any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"lost", "damage", "scrap", "LOST"})
        void lostStatuses_whenOpen_marksLostAndRefunds(String ghnStatus) {
            ReturnRequest rr = givenByTrackingCode(ReturnRequestStatus.SHIPPED_BACK);

            assertThat(service.applyGhnReturnStatus(CODE, ghnStatus, "Mất hàng")).isTrue();

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.LOST);
            assertThat(rr.getResolutionNote()).isEqualTo("Mất hàng");
            assertThat(rr.getResolvedAt()).isNotNull();
            verify(queueService).dequeue(QueueType.RETURN, RR_ID.toString());
            verify(orderService).refundOrderForReturn(eq(ORDER_ID), anyString());
        }

        @Test
        void lost_withBlankReason_usesStatusAsNote() {
            ReturnRequest rr = givenByTrackingCode(ReturnRequestStatus.APPROVED);

            service.applyGhnReturnStatus(CODE, "damage", " ");

            assertThat(rr.getResolutionNote()).isEqualTo("damage");
        }

        @Test
        void lost_whenAlreadyClosed_doesNothing() {
            ReturnRequest rr = givenByTrackingCode(ReturnRequestStatus.VALID);

            assertThat(service.applyGhnReturnStatus(CODE, "lost", "x")).isTrue();

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.VALID);
            verify(orderService, never()).refundOrderForReturn(any(), anyString());
        }

        @Test
        void nullStatus_noChange() {
            ReturnRequest rr = givenByTrackingCode(ReturnRequestStatus.APPROVED);

            assertThat(service.applyGhnReturnStatus(CODE, null, null)).isTrue();

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.APPROVED);
            verify(returnRequestRepository, never()).save(any());
        }

        @Test
        void unknownStatus_noChange() {
            ReturnRequest rr = givenByTrackingCode(ReturnRequestStatus.APPROVED);

            assertThat(service.applyGhnReturnStatus(CODE, "ready_to_pick", null)).isTrue();

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.APPROVED);
        }

        @Test
        void shipBack_delivered_marksDelivered_keepsInvalidConclusion() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INVALID);
            rr.setShipBackStatus(com.rehome.rehome.entity.enums.ShipBackStatus.SHIPPING);
            rr.setShipBackTrackingCode("GHN-SB-1");
            rr.setResolutionNote("Không hợp lệ: hàng không đúng mô tả");
            Instant concludedAt = Instant.parse("2026-12-01T03:00:00Z");
            rr.setResolvedAt(concludedAt);
            when(returnRequestRepository.findByGhnReturnTrackingCode("GHN-SB-1")).thenReturn(Optional.empty());
            when(returnRequestRepository.findByShipBackTrackingCode("GHN-SB-1")).thenReturn(Optional.of(rr));

            assertThat(service.applyGhnReturnStatus("GHN-SB-1", "delivered", null)).isTrue();

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.INVALID);
            assertThat(rr.getShipBackStatus()).isEqualTo(com.rehome.rehome.entity.enums.ShipBackStatus.DELIVERED);
            assertThat(rr.getShipBackDeliveredAt()).isNotNull();
            // B50: không ghi đè kết luận kiểm định của Moderator
            assertThat(rr.getResolvedAt()).isEqualTo(concludedAt);
            assertThat(rr.getResolutionNote()).isEqualTo("Không hợp lệ: hàng không đúng mô tả");
            verify(returnRequestRepository).save(rr);
            verify(businessNotifications).returned(eq(rr), any(), anyString(), anyString());
        }

        @ParameterizedTest
        @ValueSource(strings = {"returned", "return", "RETURNED"})
        void shipBack_returned_marksFailedSwitchesToWarehousePickupWithNew7DayDeadline(String ghnStatus) {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.INVALID);
            rr.setShipBackStatus(com.rehome.rehome.entity.enums.ShipBackStatus.SHIPPING);
            rr.setInvalidReturnChoice(com.rehome.rehome.entity.enums.InvalidReturnChoice.SHIP_BACK);
            rr.setShipBackFee(new BigDecimal("25000"));
            rr.setShipBackTrackingCode("GHN-SB-2");
            when(returnRequestRepository.findByGhnReturnTrackingCode("GHN-SB-2")).thenReturn(Optional.empty());
            when(returnRequestRepository.findByShipBackTrackingCode("GHN-SB-2")).thenReturn(Optional.of(rr));

            Instant before = Instant.now();
            assertThat(service.applyGhnReturnStatus("GHN-SB-2", ghnStatus, "Không liên lạc được")).isTrue();

            assertThat(rr.getShipBackStatus()).isEqualTo(com.rehome.rehome.entity.enums.ShipBackStatus.FAILED);
            assertThat(rr.getShipBackFailedAt()).isNotNull();
            assertThat(rr.getInvalidReturnChoice()).isEqualTo(com.rehome.rehome.entity.enums.InvalidReturnChoice.WAREHOUSE_PICKUP);
            assertThat(rr.getPickupDeadline()).isAfter(before.plus(6, ChronoUnit.DAYS));
            assertThat(rr.getResolvedAt()).isNull();
            verify(orderService, never()).refundOrderForReturn(any(), anyString());
            verify(businessNotifications).returned(eq(rr), any(), anyString(), anyString());
        }
    }

    // ------------------------------------------------------------------ markLost (API 89)

    @Nested
    class MarkLost {

        @Test
        void nullRequest_throwsBadRequest() {
            assertThatThrownBy(() -> service.markLost(moderator, RR_ID, null)).isInstanceOf(BadRequestException.class);
        }

        @Test
        void blankNote_throwsBadRequest() {
            assertThatThrownBy(() -> service.markLost(moderator, RR_ID, lostReq(" ")))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("note");
        }

        @Test
        void notFound() {
            when(returnRequestRepository.findById(RR_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.markLost(moderator, RR_ID, lostReq("n")))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void alreadyLost_returnsWithoutRefund() {
            givenReturnRequest(ReturnRequestStatus.LOST);

            ReturnRequestResponse res = service.markLost(moderator, RR_ID, lostReq("n"));

            assertThat(res.getStatus()).isEqualTo("LOST");
            verifyNoInteractions(orderService);
            verify(returnRequestRepository, never()).save(any());
        }

        @Test
        void alreadyResolved_throwsConflict() {
            givenReturnRequest(ReturnRequestStatus.VALID);

            assertThatThrownBy(() -> service.markLost(moderator, RR_ID, lostReq("n")))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("xử lý xong");
        }

        @ParameterizedTest
        @ValueSource(strings = {"PENDING", "APPROVED", "SHIPPED_BACK", "INSPECTING"})
        void openStatus_marksLostAndRefunds(String statusName) {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.valueOf(statusName));

            ReturnRequestResponse res = service.markLost(moderator, RR_ID, lostReq("GHN làm mất"));

            assertThat(rr.getStatus()).isEqualTo(ReturnRequestStatus.LOST);
            assertThat(rr.getResolutionNote()).isEqualTo("GHN làm mất");
            assertThat(rr.getResolvedAt()).isNotNull();
            assertThat(res.getStatus()).isEqualTo("LOST");
            verify(returnRequestRepository).save(rr);
            verify(queueService).dequeue(QueueType.RETURN, RR_ID.toString());
            verify(orderService).refundOrderForReturn(eq(ORDER_ID), anyString());
        }
    }

    // ------------------------------------------------------------------ B49: DEGRADED + RELIST hết kỳ

    @Nested
    class B49ItemActions {

        private final List<String> evidence = List.of("https://img/d1.jpg", "https://img/d2.jpg");

        private Product givenOnSaleAfterRelist(Instant endOfTermDeadline) {
            Product product = Product.builder().id("PROD-RELIST").name("Áo relist")
                    .member(Account.builder().id(UUID.randomUUID()).build())
                    .status(ProductStatus.ON_SALE).endOfTermDeadline(endOfTermDeadline).build();
            OrderItem orderItem = mock(OrderItem.class);
            when(orderItem.getProduct()).thenReturn(product);
            when(orderItemRepository.findAllByOrder_Id(ORDER_ID)).thenReturn(List.of(orderItem));
            when(productRepository.findByIdForUpdate(product.getId())).thenReturn(Optional.of(product));
            return product;
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        void degraded_opensReturnShippingCase_regardlessOfInspectionFlag(boolean inspectionFlag) {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.VALID);
            rr.setDegraded(inspectionFlag);
            OrderItem orderItem = givenOrderItem();

            var response = service.applyItemAction(moderator, RR_ID,
                    new com.rehome.rehome.dto.request.ApplyReturnItemActionRequest("degraded", evidence, "Rách vai"));

            verify(degradedItemCaseService).openForReturn(moderator, rr, orderItem, evidence, "Rách vai");
            assertThat(rr.getItemAction()).isEqualTo(ReturnedItemAction.DEGRADED);
            assertThat(rr.getDegraded()).isTrue();
            assertThat(response.getItemAction()).isEqualTo("DEGRADED");
            verify(orderService, never()).applyReturnedItemAction(any(), any());
            verify(orderService, never()).refundOrderForReturn(any(), any());
        }

        @Test
        void degraded_caseServiceRejects_itemActionNotSaved() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.VALID);
            givenOrderItem();
            when(degradedItemCaseService.openForReturn(any(), any(), any(), any(), any()))
                    .thenThrow(new com.rehome.rehome.exception.AppException(
                            com.rehome.rehome.exception.ErrorCode.DEGRADED_ITEM_CASE_PHOTOS_INVALID));

            assertThatThrownBy(() -> service.applyItemAction(moderator, RR_ID,
                    new com.rehome.rehome.dto.request.ApplyReturnItemActionRequest("DEGRADED", List.of("one"), "x")))
                    .isInstanceOf(com.rehome.rehome.exception.AppException.class);

            assertThat(rr.getItemAction()).isNull();
            verify(returnRequestRepository, never()).save(rr);
        }

        @Test
        void degraded_secondTime_conflict() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.VALID);
            rr.setItemAction(ReturnedItemAction.DEGRADED);

            assertThatThrownBy(() -> service.applyItemAction(moderator, RR_ID,
                    new com.rehome.rehome.dto.request.ApplyReturnItemActionRequest("DEGRADED", evidence, "x")))
                    .isInstanceOf(ConflictException.class);
            verifyNoInteractions(degradedItemCaseService);
        }

        @Test
        void relist_staleDegradedFlagWithoutCase_isAllowed() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.VALID);
            rr.setDegraded(true);
            when(degradedItemCaseRepository.findFirstByReturnRequest_IdOrderByCreatedAtDesc(RR_ID))
                    .thenReturn(Optional.empty());

            service.applyItemAction(moderator, RR_ID,
                    new com.rehome.rehome.dto.request.ApplyReturnItemActionRequest("RELIST"));

            assertThat(rr.getItemAction()).isEqualTo(ReturnedItemAction.RELIST);
            verify(orderService).applyReturnedItemAction(ORDER_ID, ReturnedItemAction.RELIST);
        }

        @Test
        void relist_degradedFlagWithLinkedCase_stillBlocked() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.VALID);
            rr.setDegraded(true);
            when(degradedItemCaseRepository.findFirstByReturnRequest_IdOrderByCreatedAtDesc(RR_ID))
                    .thenReturn(Optional.of(DegradedItemCase.builder().id(UUID.randomUUID()).build()));

            assertThatThrownBy(() -> service.applyItemAction(moderator, RR_ID,
                    new com.rehome.rehome.dto.request.ApplyReturnItemActionRequest("RELIST")))
                    .isInstanceOf(ConflictException.class);
            assertThat(rr.getItemAction()).isNull();
            verify(orderService, never()).applyReturnedItemAction(any(), any());
        }

        @Test
        void relist_termStillRunning_staysOnSale() {
            givenReturnRequest(ReturnRequestStatus.VALID);
            Product product = givenOnSaleAfterRelist(Instant.now().plus(10, ChronoUnit.DAYS));

            service.applyItemAction(moderator, RR_ID,
                    new com.rehome.rehome.dto.request.ApplyReturnItemActionRequest("RELIST"));

            verify(orderService).applyReturnedItemAction(ORDER_ID, ReturnedItemAction.RELIST);
            assertThat(product.getStatus()).isEqualTo(ProductStatus.ON_SALE);
            verifyNoInteractions(endOfTermDecisionService);
        }

        @Test
        void relist_afterFinalTermEnded_goesToWarehouseAndOpensEndOfTermDecision() {
            givenReturnRequest(ReturnRequestStatus.VALID);
            Product product = givenOnSaleAfterRelist(Instant.now().minus(1, ChronoUnit.DAYS));

            service.applyItemAction(moderator, RR_ID,
                    new com.rehome.rehome.dto.request.ApplyReturnItemActionRequest("RELIST"));

            assertThat(product.getStatus()).isEqualTo(ProductStatus.WAREHOUSE);
            verify(productRepository).save(product);
            verify(endOfTermDecisionService).createDecision(eq(product), any(Instant.class));
        }

        @Test
        void response_termExpired_andDegradedCaseSource() {
            ReturnRequest rr = givenReturnRequest(ReturnRequestStatus.VALID);
            OrderItem orderItem = givenOrderItem();
            when(orderItem.getProduct().getEndOfTermDeadline()).thenReturn(Instant.now().minus(1, ChronoUnit.HOURS));
            DegradedItemCase degradedCase = DegradedItemCase.builder().id(UUID.randomUUID())
                    .source(com.rehome.rehome.entity.enums.DegradedItemCaseSource.RETURN_SHIPPING).build();
            when(degradedItemCaseRepository.findFirstByReturnRequest_IdOrderByCreatedAtDesc(RR_ID))
                    .thenReturn(Optional.of(degradedCase));

            ReturnRequestResponse response = service.getDetailForModerator(moderator, RR_ID);

            assertThat(response.isTermExpired()).isTrue();
            assertThat(response.getDegradedCaseId()).isEqualTo(degradedCase.getId().toString());
            assertThat(response.getDegradedCaseSource()).isEqualTo("RETURN_SHIPPING");
            assertThat(rr.getId()).isEqualTo(RR_ID);
        }

        @Test
        void response_termNotExpired() {
            givenReturnRequest(ReturnRequestStatus.VALID);
            OrderItem orderItem = givenOrderItem();
            when(orderItem.getProduct().getEndOfTermDeadline()).thenReturn(Instant.now().plus(5, ChronoUnit.DAYS));

            ReturnRequestResponse response = service.getDetailForModerator(moderator, RR_ID);

            assertThat(response.isTermExpired()).isFalse();
            assertThat(response.getDegradedCaseSource()).isNull();
        }
    }
}
