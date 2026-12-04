package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.component.AuditLogger;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.InvalidReturnChoice;
import com.rehome.rehome.entity.enums.NotificationTargetType;
import com.rehome.rehome.entity.enums.NotificationType;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.enums.ReturnRequestStatus;
import com.rehome.rehome.entity.enums.ShipBackStatus;
import com.rehome.rehome.entity.enums.UnclaimedReason;
import com.rehome.rehome.entity.enums.WarehouseAuditGroup;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.ReturnRequest;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.repository.OrderItemRepository;
import com.rehome.rehome.repository.ProductRepository;
import com.rehome.rehome.repository.ReturnRequestRepository;
import com.rehome.rehome.util.NotificationFormatting;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import com.rehome.rehome.service.QueueService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import com.rehome.rehome.service.QueueService;
import com.rehome.rehome.entity.enums.QueueType;
@ExtendWith(MockitoExtension.class)
class ReturnRequestAutoExpireServiceImplTest {

    @Mock
    ReturnRequestRepository returnRequestRepository;

    @InjectMocks
    ReturnRequestAutoExpireServiceImpl service;

    @Mock
    private QueueService queueService;

    @Mock
    private com.rehome.rehome.component.BusinessNotifications businessNotifications;

    @Mock
    private OrderItemRepository orderItemRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private AuditLogger auditLogger;

    ReturnRequest approved1;
    ReturnRequest approved2;

    @BeforeEach
    void setup() {
        approved1 = ReturnRequest.builder().id(UUID.randomUUID())
                .status(ReturnRequestStatus.APPROVED)
                .handoverDeadline(Instant.now().minus(1, ChronoUnit.HOURS))
                .build();
        approved2 = ReturnRequest.builder().id(UUID.randomUUID())
                .status(ReturnRequestStatus.APPROVED)
                .handoverDeadline(Instant.now().minus(2, ChronoUnit.DAYS))
                .build();
    }

    // ==================== cancelNotHandedOverRequests (F-069) ====================

    @Test
    @DisplayName("cancelNotHandedOverRequests: không có yêu cầu quá hạn -> không lưu gì")
    void cancelNotHandedOver_noneExpired_doesNothing() {
        when(returnRequestRepository.findAllByStatusAndHandoverDeadlineBefore(
                eq(ReturnRequestStatus.APPROVED), any(Instant.class))).thenReturn(List.of());

        service.cancelNotHandedOverRequests();

        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("cancelNotHandedOverRequests: quá hạn bàn giao -> CANCELLED, ghi chú, resolvedAt, lưu từng yêu cầu")
    void cancelNotHandedOver_expired_areCancelled() {
        when(returnRequestRepository.findAllByStatusAndHandoverDeadlineBefore(
                eq(ReturnRequestStatus.APPROVED), any(Instant.class)))
                .thenReturn(List.of(approved1, approved2));

        Instant before = Instant.now();
        service.cancelNotHandedOverRequests();

        ArgumentCaptor<ReturnRequest> captor = ArgumentCaptor.forClass(ReturnRequest.class);
        verify(returnRequestRepository, times(2)).save(captor.capture());
        assertThat(captor.getAllValues()).containsExactlyInAnyOrder(approved1, approved2);

        for (ReturnRequest r : List.of(approved1, approved2)) {
            assertThat(r.getStatus()).isEqualTo(ReturnRequestStatus.CANCELLED);
            assertThat(r.getResolutionNote()).isEqualTo("Quá hạn bàn giao hàng trả cho GHN, yêu cầu bị hủy tự động.");
            assertThat(r.getResolvedAt()).isNotNull().isAfterOrEqualTo(before);
        }
    }

    @Test
    @DisplayName("cancelNotHandedOverRequests: chỉ truy vấn trạng thái APPROVED với mốc là thời điểm hiện tại")
    void cancelNotHandedOver_queriesApprovedBeforeNow() {
        when(returnRequestRepository.findAllByStatusAndHandoverDeadlineBefore(any(), any()))
                .thenReturn(List.of());

        Instant before = Instant.now();
        service.cancelNotHandedOverRequests();
        Instant after = Instant.now();

        ArgumentCaptor<Instant> instantCaptor = ArgumentCaptor.forClass(Instant.class);
        verify(returnRequestRepository).findAllByStatusAndHandoverDeadlineBefore(
                eq(ReturnRequestStatus.APPROVED), instantCaptor.capture());
        assertThat(instantCaptor.getValue()).isBetween(before, after);
    }

    // ==================== expireUncollectedInvalidReturns (F-071, B48) ====================

    private Order invalidReturnOrder() {
        return Order.builder()
                .id(UUID.randomUUID())
                .orderNo("ORD-2026-000123")
                .buyer(Account.builder().id(UUID.randomUUID()).build())
                .warehouse(Warehouse.builder().id(UUID.randomUUID()).build())
                .build();
    }

    private ReturnRequest overdueInvalid(Order order, ShipBackStatus shipBackStatus) {
        return ReturnRequest.builder()
                .id(UUID.randomUUID())
                .order(order)
                .status(ReturnRequestStatus.INVALID)
                .invalidReturnChoice(shipBackStatus == null ? InvalidReturnChoice.WAREHOUSE_PICKUP
                        : InvalidReturnChoice.SHIP_BACK)
                .shipBackStatus(shipBackStatus)
                .pickupDeadline(Instant.now().minus(1, ChronoUnit.HOURS))
                .build();
    }

    private Product soldProductIn(Order order, String sku, String name) {
        Product product = Product.builder().id(sku).name(name).status(ProductStatus.SOLD).build();
        OrderItem item = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product).build();
        lenient().when(orderItemRepository.findAllByOrder_Id(order.getId())).thenReturn(List.of(item));
        lenient().when(productRepository.findByIdForUpdate(sku)).thenReturn(Optional.of(product));
        return product;
    }

    private void givenOverdue(ReturnRequest... requests) {
        when(returnRequestRepository.findUncollectedInvalidIdsPastPickupDeadline(any(Instant.class)))
                .thenReturn(java.util.Arrays.stream(requests).map(ReturnRequest::getId).toList());
        for (ReturnRequest r : requests) {
            lenient().when(returnRequestRepository.findByIdForUpdate(r.getId())).thenReturn(Optional.of(r));
        }
    }

    @Test
    @DisplayName("expireUncollectedInvalidReturns: không có yêu cầu quá hạn -> không lưu, không thông báo")
    void expireUncollected_noneExpired_doesNothing() {
        when(returnRequestRepository.findUncollectedInvalidIdsPastPickupDeadline(any(Instant.class)))
                .thenReturn(List.of());

        service.expireUncollectedInvalidReturns();

        verify(returnRequestRepository, never()).save(any());
        verifyNoInteractions(productRepository, businessNotifications, auditLogger);
    }

    @Test
    @DisplayName("expireUncollectedInvalidReturns: quá hạn, chưa nhận -> món UNCLAIMED (nguồn INVALID_RETURN_NOT_COLLECTED), "
            + "đóng yêu cầu, ghi log kho, báo người mua")
    void expireUncollected_marksProductUnclaimedAndNotifiesBuyer() {
        Order order = invalidReturnOrder();
        ReturnRequest request = overdueInvalid(order, null);
        Product product = soldProductIn(order, "HCM-AT-000001", "Áo thun Routine");
        givenOverdue(request);

        Instant before = Instant.now();
        service.expireUncollectedInvalidReturns();

        assertThat(product.getStatus()).isEqualTo(ProductStatus.UNCLAIMED);
        assertThat(product.getUnclaimedReason()).isEqualTo(UnclaimedReason.INVALID_RETURN_NOT_COLLECTED);
        assertThat(product.getUnclaimedReturnRequestId()).isEqualTo(request.getId());
        verify(productRepository).save(product);

        assertThat(request.getStatus()).isEqualTo(ReturnRequestStatus.INVALID);
        assertThat(request.getResolutionNote())
                .isEqualTo("Quá hạn nhận lại tại điểm ký gửi, món chuyển sang vô thừa nhận.");
        assertThat(request.getResolvedAt()).isNotNull().isAfterOrEqualTo(before);
        verify(returnRequestRepository).save(request);

        verify(auditLogger).logWarehouseOp(isNull(), eq(order.getWarehouse()), eq(WarehouseAuditGroup.INVENTORY),
                eq("MARK_UNCLAIMED_INVALID_RETURN"), eq("RETURN_REQUEST"), eq(request.getId().toString()),
                eq("UNCLAIMED"), eq("ORD-2026-000123"));
        verify(businessNotifications).send(order.getBuyer(), NotificationType.ORDER_UPDATE,
                "Hàng trả đã quá hạn nhận lại",
                "Bạn không nhận lại món Áo thun Routine (đơn ORD-2026-000123) trước hạn "
                        + NotificationFormatting.deadline(request.getPickupDeadline())
                        + ". Món đã được chuyển sang diện vô thừa nhận và sẽ được trao cho tổ chức từ thiện đối tác.",
                NotificationTargetType.RETURN_REQUEST, request.getId());
    }

    @Test
    @DisplayName("expireUncollectedInvalidReturns: đang chờ trả phí gửi lại -> xoá lựa chọn chưa trả rồi vẫn chuyển vô thừa nhận")
    void expireUncollected_awaitingPayment_clearsChoiceAndMarksUnclaimed() {
        Order order = invalidReturnOrder();
        ReturnRequest request = overdueInvalid(order, ShipBackStatus.AWAITING_PAYMENT);
        request.setShipBackFee(new java.math.BigDecimal("25000"));
        Product product = soldProductIn(order, "HCM-AT-000002", "Quần jean");
        givenOverdue(request);

        service.expireUncollectedInvalidReturns();

        assertThat(request.getInvalidReturnChoice()).isNull();
        assertThat(request.getShipBackStatus()).isNull();
        assertThat(request.getShipBackFee()).isNull();
        assertThat(request.getResolvedAt()).isNotNull();
        assertThat(product.getStatus()).isEqualTo(ProductStatus.UNCLAIMED);
    }

    @ParameterizedTest
    @EnumSource(value = ShipBackStatus.class, names = {"PAID", "SHIPPING", "DELIVERED"})
    @DisplayName("expireUncollectedInvalidReturns: ship-back PAID / SHIPPING / DELIVERED -> không đổi gì")
    void expireUncollected_shipBackInProgressOrDone_untouched(ShipBackStatus shipBackStatus) {
        Order order = invalidReturnOrder();
        ReturnRequest request = overdueInvalid(order, shipBackStatus);
        Product product = soldProductIn(order, "HCM-AT-000003", "Váy");
        givenOverdue(request);

        service.expireUncollectedInvalidReturns();

        assertThat(request.getResolvedAt()).isNull();
        assertThat(request.getResolutionNote()).isNull();
        assertThat(product.getStatus()).isEqualTo(ProductStatus.SOLD);
        verify(returnRequestRepository, never()).save(any());
        verify(productRepository, never()).save(any());
        verifyNoInteractions(businessNotifications, auditLogger);
    }

    @Test
    @DisplayName("expireUncollectedInvalidReturns: đã nhận tại quầy (pickedUpAt có giá trị) -> không đổi gì")
    void expireUncollected_alreadyPickedUp_untouched() {
        Order order = invalidReturnOrder();
        ReturnRequest request = overdueInvalid(order, null);
        // Quầy giao hàng giữa lúc job lấy danh sách id và lúc khoá dòng
        request.setPickedUpAt(Instant.now().minus(5, ChronoUnit.MINUTES));
        Product product = soldProductIn(order, "HCM-AT-000004", "Áo khoác");
        givenOverdue(request);

        service.expireUncollectedInvalidReturns();

        assertThat(product.getStatus()).isEqualTo(ProductStatus.SOLD);
        assertThat(request.getResolutionNote()).isNull();
        verify(returnRequestRepository, never()).save(any());
        verify(productRepository, never()).save(any());
        verifyNoInteractions(businessNotifications, auditLogger);
    }

    @Test
    @DisplayName("expireUncollectedInvalidReturns: đã đóng ở giao dịch khác sau khi lấy id -> không xử lý lại")
    void expireUncollected_resolvedConcurrently_untouched() {
        Order order = invalidReturnOrder();
        ReturnRequest request = overdueInvalid(order, null);
        request.setResolvedAt(Instant.now());
        givenOverdue(request);

        service.expireUncollectedInvalidReturns();

        verify(returnRequestRepository, never()).save(any());
        verifyNoInteractions(productRepository, businessNotifications, auditLogger);
    }

    @Test
    @DisplayName("expireUncollectedInvalidReturns: món không còn SOLD -> không đổi trạng thái món, nhưng vẫn đóng yêu cầu")
    void expireUncollected_productNotSold_keepsProductStatus() {
        Order order = invalidReturnOrder();
        ReturnRequest request = overdueInvalid(order, null);
        Product product = soldProductIn(order, "HCM-AT-000005", "Áo len");
        product.setStatus(ProductStatus.DONATED);
        givenOverdue(request);

        service.expireUncollectedInvalidReturns();

        assertThat(product.getStatus()).isEqualTo(ProductStatus.DONATED);
        assertThat(product.getUnclaimedReason()).isNull();
        verify(productRepository, never()).save(any());
        assertThat(request.getResolvedAt()).isNotNull();
    }

    @Test
    @DisplayName("hai job độc lập: job hủy quá hạn bàn giao không đụng tới danh sách quá hạn nhận lại")
    void jobs_areIndependent() {
        when(returnRequestRepository.findAllByStatusAndHandoverDeadlineBefore(any(), any()))
                .thenReturn(List.of());

        service.cancelNotHandedOverRequests();

        verify(returnRequestRepository, never()).findUncollectedInvalidIdsPastPickupDeadline(any());
    }

    // ==================== remindInvalidReturnPickupDeadline (B48) ====================

    private ReturnRequest dueTomorrow(Order order, ShipBackStatus shipBackStatus) {
        ReturnRequest request = overdueInvalid(order, shipBackStatus);
        request.setPickupDeadline(Instant.now().plus(20, ChronoUnit.HOURS));
        return request;
    }

    private void givenDueSoon(ReturnRequest... requests) {
        when(returnRequestRepository.findAllByStatusAndPickupDeadlineBetweenAndResolvedAtIsNullAndPickedUpAtIsNull(
                eq(ReturnRequestStatus.INVALID), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of(requests));
    }

    private void givenItemsWithProduct(Order order, String name) {
        Product product = Product.builder().id("SKU-" + name).name(name).status(ProductStatus.SOLD).build();
        lenient().when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(order.getId()))
                .thenReturn(List.of(OrderItem.builder().id(UUID.randomUUID()).order(order).product(product).build()));
    }

    @Test
    @DisplayName("remindInvalidReturnPickupDeadline: truy vấn đúng cửa sổ [bây giờ, bây giờ + 1 ngày]")
    void remind_queriesOneDayWindow() {
        when(returnRequestRepository.findAllByStatusAndPickupDeadlineBetweenAndResolvedAtIsNullAndPickedUpAtIsNull(
                any(), any(), any())).thenReturn(List.of());

        Instant before = Instant.now();
        service.remindInvalidReturnPickupDeadline();

        ArgumentCaptor<Instant> from = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> to = ArgumentCaptor.forClass(Instant.class);
        verify(returnRequestRepository).findAllByStatusAndPickupDeadlineBetweenAndResolvedAtIsNullAndPickedUpAtIsNull(
                eq(ReturnRequestStatus.INVALID), from.capture(), to.capture());
        assertThat(from.getValue()).isAfterOrEqualTo(before);
        assertThat(java.time.Duration.between(from.getValue(), to.getValue())).isEqualTo(java.time.Duration.ofDays(1));
    }

    @Test
    @DisplayName("remindInvalidReturnPickupDeadline: còn dưới 1 ngày -> nhắc người mua và ghi pickupReminderSentAt")
    void remind_dueWithinOneDay_notifiesOnce() {
        Order order = invalidReturnOrder();
        ReturnRequest request = dueTomorrow(order, null);
        givenItemsWithProduct(order, "Áo thun Routine");
        givenDueSoon(request);

        service.remindInvalidReturnPickupDeadline();

        verify(businessNotifications).send(order.getBuyer(), NotificationType.ORDER_UPDATE,
                "Sắp hết hạn nhận lại hàng trả",
                "Còn 1 ngày để nhận lại món Áo thun Routine tại điểm ký gửi hoặc trả phí gửi lại.",
                NotificationTargetType.RETURN_REQUEST, request.getId());
        assertThat(request.getPickupReminderSentAt()).isNotNull();
        verify(returnRequestRepository).save(request);
    }

    @Test
    @DisplayName("remindInvalidReturnPickupDeadline: đã nhắc cho hạn này -> không nhắc lần hai")
    void remind_alreadyRemindedForThisDeadline_skips() {
        Order order = invalidReturnOrder();
        ReturnRequest request = dueTomorrow(order, null);
        request.setPickupReminderSentAt(Instant.now().minus(10, ChronoUnit.MINUTES));
        givenDueSoon(request);

        service.remindInvalidReturnPickupDeadline();

        verifyNoInteractions(businessNotifications);
        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("remindInvalidReturnPickupDeadline: gửi lại thất bại đặt hạn mới -> nhắc lại, không mời trả phí gửi lại")
    void remind_afterShipBackFailed_remindsAgainWithoutShipBackOption() {
        Order order = invalidReturnOrder();
        ReturnRequest request = dueTomorrow(order, ShipBackStatus.FAILED);
        // Lần nhắc trước thuộc về hạn cũ, trước khi GHN hoàn hàng về
        request.setPickupReminderSentAt(Instant.now().minus(5, ChronoUnit.DAYS));
        givenItemsWithProduct(order, "Quần jean");
        givenDueSoon(request);

        service.remindInvalidReturnPickupDeadline();

        verify(businessNotifications).send(order.getBuyer(), NotificationType.ORDER_UPDATE,
                "Sắp hết hạn nhận lại hàng trả",
                "Còn 1 ngày để nhận lại món Quần jean tại điểm ký gửi.",
                NotificationTargetType.RETURN_REQUEST, request.getId());
    }

    @ParameterizedTest
    @EnumSource(value = ShipBackStatus.class, names = {"PAID", "SHIPPING", "DELIVERED"})
    @DisplayName("remindInvalidReturnPickupDeadline: ship-back PAID / SHIPPING / DELIVERED -> không nhắc")
    void remind_shipBackInProgressOrDone_skips(ShipBackStatus shipBackStatus) {
        Order order = invalidReturnOrder();
        givenDueSoon(dueTomorrow(order, shipBackStatus));

        service.remindInvalidReturnPickupDeadline();

        verifyNoInteractions(businessNotifications);
        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("expireOverdueShipBackPayments: quá hạn trả phí -> xoá lựa chọn, phí, địa chỉ và thông báo cho người mua")
    void expireOverdueShipBackPayments_clearsSelectionAndNotifies() {
        com.rehome.rehome.entity.marketplace.Order order = com.rehome.rehome.entity.marketplace.Order.builder()
                .id(UUID.randomUUID())
                .orderNo("ORD-001")
                .build();
        ReturnRequest overdue = ReturnRequest.builder()
                .id(UUID.randomUUID())
                .order(order)
                .status(ReturnRequestStatus.INVALID)
                .invalidReturnChoice(com.rehome.rehome.entity.enums.InvalidReturnChoice.SHIP_BACK)
                .shipBackStatus(com.rehome.rehome.entity.enums.ShipBackStatus.AWAITING_PAYMENT)
                .shipBackFee(new java.math.BigDecimal("25000"))
                .shipBackFeeDeadline(Instant.now().minusSeconds(30))
                .shipBackAddressId(UUID.randomUUID())
                .shipBackRecipientName("Người mua")
                .pickupDeadline(Instant.now().plus(3, ChronoUnit.DAYS))
                .build();

        when(returnRequestRepository.findAllByShipBackStatusAndShipBackFeeDeadlineBefore(
                eq(com.rehome.rehome.entity.enums.ShipBackStatus.AWAITING_PAYMENT), any(Instant.class)))
                .thenReturn(List.of(overdue));

        service.expireOverdueShipBackPayments();

        assertThat(overdue.getInvalidReturnChoice()).isNull();
        assertThat(overdue.getShipBackStatus()).isNull();
        assertThat(overdue.getShipBackFee()).isNull();
        assertThat(overdue.getShipBackFeeDeadline()).isNull();
        assertThat(overdue.getShipBackAddressId()).isNull();
        assertThat(overdue.getShipBackRecipientName()).isNull();
        verify(returnRequestRepository).save(overdue);
        verify(businessNotifications).returned(eq(overdue), any(), any(), any());
    }
}
