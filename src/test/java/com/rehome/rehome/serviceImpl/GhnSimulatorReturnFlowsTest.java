package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.dto.request.GhnWebhookPayload;
import com.rehome.rehome.dto.response.SimulateGhnStatusResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.ReturnRequestStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.enums.ShipBackStatus;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.ReturnRequest;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.exception.BadRequestException;
import com.rehome.rehome.exception.ConflictException;
import com.rehome.rehome.exception.ForbiddenException;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.OrderRepository;
import com.rehome.rehome.repository.ReturnRequestRepository;
import com.rehome.rehome.service.GhnWebhookService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Giả lập GHN cho 2 chiều trả hàng: người mua → kho (mã thu hồi) và kho → người mua (gửi lại hàng không hợp lệ). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GhnSimulatorReturnFlowsTest {

    private static final String EMAIL = "moderator1@rehome.com";

    @Mock private AccountRepository accountRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private ReturnRequestRepository returnRequestRepository;
    @Mock private GhnWebhookService ghnWebhookService;

    @InjectMocks private GhnSimulatorServiceImpl service;

    private UUID returnId;
    private Account moderator;
    private ReturnRequest returnRequest;

    @BeforeEach
    void setUp() {
        returnId = UUID.randomUUID();
        Warehouse warehouse = Warehouse.builder().id(UUID.randomUUID()).build();
        moderator = Account.builder().email(EMAIL).role(Role.MODERATOR).warehouse(warehouse).build();
        Order order = Order.builder().id(UUID.randomUUID()).orderNo("DH-0001").warehouse(warehouse).build();
        returnRequest = ReturnRequest.builder().id(returnId).order(order).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(moderator));
        when(returnRequestRepository.findById(returnId)).thenReturn(Optional.of(returnRequest));
    }

    private List<GhnWebhookPayload> captureAll(int times) {
        ArgumentCaptor<GhnWebhookPayload> captor = ArgumentCaptor.forClass(GhnWebhookPayload.class);
        verify(ghnWebhookService, times(times)).handleWebhook(captor.capture());
        return captor.getAllValues();
    }

    @Nested
    class ReturnPickup {

        @BeforeEach
        void approvedReturn() {
            returnRequest.setStatus(ReturnRequestStatus.APPROVED);
            returnRequest.setGhnReturnTrackingCode("GHN-RT-1");
        }

        @Test
        void picked_sendsReturnTrackingCodeToWebhook() {
            doAnswer(inv -> {
                returnRequest.setStatus(ReturnRequestStatus.SHIPPED_BACK);
                return null;
            }).when(ghnWebhookService).handleWebhook(any());

            SimulateGhnStatusResponse result = service.simulateReturnPickup(EMAIL, returnId, "picked");

            GhnWebhookPayload payload = captureAll(1).get(0);
            assertThat(payload.getOrderCode()).isEqualTo("GHN-RT-1");
            assertThat(payload.getStatus()).isEqualTo("picked");
            assertThat(result.getStatus()).isEqualTo("SHIPPED_BACK");
            assertThat(result.getReturnRequestId()).isEqualTo(returnId.toString());
            assertThat(result.getGhnStatusLabel()).isEqualTo("GHN đã lấy hàng trả từ người mua");
        }

        @Test
        void delivered_fromApproved_firesPickedFirst_likeRealGhn() {
            service.simulateReturnPickup(EMAIL, returnId, "delivered");

            List<GhnWebhookPayload> sent = captureAll(2);
            assertThat(sent).extracting(GhnWebhookPayload::getStatus).containsExactly("picked", "delivered");
        }

        @Test
        void delivered_whenAlreadyShippedBack_firesOnlyDelivered() {
            returnRequest.setStatus(ReturnRequestStatus.SHIPPED_BACK);

            SimulateGhnStatusResponse result = service.simulateReturnPickup(EMAIL, returnId, "delivered");

            assertThat(captureAll(1).get(0).getStatus()).isEqualTo("delivered");
            assertThat(result.getGhnStatusLabel()).isEqualTo("Hàng trả đã về điểm ký gửi");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"delivering", "lost", "returned"})
        void rejectsOtherStatuses(String status) {
            assertThatThrownBy(() -> service.simulateReturnPickup(EMAIL, returnId, status))
                    .isInstanceOf(BadRequestException.class);
            verifyNoInteractions(ghnWebhookService);
        }

        @Test
        void rejectsWithoutTrackingCode() {
            returnRequest.setGhnReturnTrackingCode(null);

            assertThatThrownBy(() -> service.simulateReturnPickup(EMAIL, returnId, "picked"))
                    .isInstanceOf(ConflictException.class)
                    .extracting(e -> ((ConflictException) e).getCode())
                    .isEqualTo("GHN_TRACKING_CODE_MISSING");
        }

        @ParameterizedTest
        @EnumSource(value = ReturnRequestStatus.class, names = {"APPROVED", "SHIPPED_BACK"}, mode = EnumSource.Mode.EXCLUDE)
        void rejectsReturnNotInTransit(ReturnRequestStatus status) {
            returnRequest.setStatus(status);

            assertThatThrownBy(() -> service.simulateReturnPickup(EMAIL, returnId, "picked"))
                    .isInstanceOf(ConflictException.class)
                    .extracting(e -> ((ConflictException) e).getCode())
                    .isEqualTo("RETURN_NOT_IN_TRANSIT");
            verify(ghnWebhookService, never()).handleWebhook(any());
        }

        @Test
        void rejectsModeratorOfAnotherWarehouse() {
            moderator.setWarehouse(Warehouse.builder().id(UUID.randomUUID()).build());

            assertThatThrownBy(() -> service.simulateReturnPickup(EMAIL, returnId, "picked"))
                    .isInstanceOf(ForbiddenException.class);
            verify(ghnWebhookService, never()).handleWebhook(any());
        }
    }

    @Nested
    class ShipBack {

        @BeforeEach
        void invalidReturnBeingShippedBack() {
            returnRequest.setStatus(ReturnRequestStatus.INVALID);
            returnRequest.setShipBackStatus(ShipBackStatus.SHIPPING);
            returnRequest.setShipBackTrackingCode("GHN-SB-1");
        }

        @Test
        void delivered_sendsShipBackTrackingCodeToWebhook() {
            doAnswer(inv -> {
                returnRequest.setShipBackStatus(ShipBackStatus.DELIVERED);
                return null;
            }).when(ghnWebhookService).handleWebhook(any());

            SimulateGhnStatusResponse result = service.simulateReturnShipBack(EMAIL, returnId, "delivered");

            GhnWebhookPayload payload = captureAll(1).get(0);
            assertThat(payload.getOrderCode()).isEqualTo("GHN-SB-1");
            assertThat(payload.getStatus()).isEqualTo("delivered");
            assertThat(result.getShipBackStatus()).isEqualTo("DELIVERED");
            assertThat(result.getGhnStatusLabel()).isEqualTo("Đã giao lại hàng cho người mua");
        }

        @Test
        void returned_marksDeliveryFailed() {
            SimulateGhnStatusResponse result = service.simulateReturnShipBack(EMAIL, returnId, "RETURNED");

            assertThat(captureAll(1).get(0).getStatus()).isEqualTo("returned");
            assertThat(result.getGhnStatusLabel()).isEqualTo("Giao lại thất bại, hàng hoàn về điểm ký gửi");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"picked", "delivering", "lost"})
        void rejectsOtherStatuses(String status) {
            assertThatThrownBy(() -> service.simulateReturnShipBack(EMAIL, returnId, status))
                    .isInstanceOf(BadRequestException.class);
            verifyNoInteractions(ghnWebhookService);
        }

        @Test
        void rejectsWithoutTrackingCode() {
            returnRequest.setShipBackTrackingCode("");

            assertThatThrownBy(() -> service.simulateReturnShipBack(EMAIL, returnId, "delivered"))
                    .isInstanceOf(ConflictException.class)
                    .extracting(e -> ((ConflictException) e).getCode())
                    .isEqualTo("GHN_TRACKING_CODE_MISSING");
        }

        @ParameterizedTest
        @EnumSource(value = ShipBackStatus.class, names = "SHIPPING", mode = EnumSource.Mode.EXCLUDE)
        void rejectsWhenShipBackNotShipping(ShipBackStatus shipBackStatus) {
            returnRequest.setShipBackStatus(shipBackStatus);

            assertThatThrownBy(() -> service.simulateReturnShipBack(EMAIL, returnId, "delivered"))
                    .isInstanceOf(ConflictException.class)
                    .extracting(e -> ((ConflictException) e).getCode())
                    .isEqualTo("SHIP_BACK_NOT_IN_TRANSIT");
            verify(ghnWebhookService, never()).handleWebhook(any());
        }

        @Test
        void rejectsWhenReturnNotInvalid() {
            returnRequest.setStatus(ReturnRequestStatus.VALID);

            assertThatThrownBy(() -> service.simulateReturnShipBack(EMAIL, returnId, "delivered"))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        void rejectsModeratorOfAnotherWarehouse() {
            moderator.setWarehouse(Warehouse.builder().id(UUID.randomUUID()).build());

            assertThatThrownBy(() -> service.simulateReturnShipBack(EMAIL, returnId, "delivered"))
                    .isInstanceOf(ForbiddenException.class);
        }
    }
}
