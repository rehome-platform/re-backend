package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.dto.request.GhnWebhookPayload;
import com.rehome.rehome.dto.response.SimulateGhnStatusResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.OrderStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.exception.BadRequestException;
import com.rehome.rehome.exception.ConflictException;
import com.rehome.rehome.exception.ForbiddenException;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.OrderRepository;
import com.rehome.rehome.repository.ReturnRequestRepository;
import com.rehome.rehome.service.GhnWebhookService;
import org.junit.jupiter.api.BeforeEach;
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

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GhnSimulatorServiceImplTest {

    private static final String EMAIL = "moderator1@rehome.com";
    private static final String TRACKING = "GHN123";

    @Mock private AccountRepository accountRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private ReturnRequestRepository returnRequestRepository;
    @Mock private GhnWebhookService ghnWebhookService;

    @InjectMocks private GhnSimulatorServiceImpl service;

    private UUID orderId;
    private Warehouse warehouse;
    private Account moderator;
    private Order order;

    @BeforeEach
    void setUp() {
        orderId = UUID.randomUUID();
        warehouse = Warehouse.builder().id(UUID.randomUUID()).build();
        moderator = Account.builder().email(EMAIL).role(Role.MODERATOR).warehouse(warehouse).build();
        order = Order.builder().id(orderId).orderNo("DH-0001").warehouse(warehouse)
                .status(OrderStatus.SHIPPING).ghnTrackingCode(TRACKING).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(moderator));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
    }

    private GhnWebhookPayload capturePayload() {
        ArgumentCaptor<GhnWebhookPayload> captor = ArgumentCaptor.forClass(GhnWebhookPayload.class);
        verify(ghnWebhookService).handleWebhook(captor.capture());
        return captor.getValue();
    }

    @Test
    void simulate_delivered_sendsTheSamePayloadGhnWouldSend() {
        doAnswer(inv -> {
            order.setStatus(OrderStatus.DELIVERED);
            return null;
        }).when(ghnWebhookService).handleWebhook(any());

        SimulateGhnStatusResponse result = service.simulate(EMAIL, orderId, "delivered");

        GhnWebhookPayload payload = capturePayload();
        assertThat(payload.getOrderCode()).isEqualTo(TRACKING);
        assertThat(payload.getStatus()).isEqualTo("delivered");
        assertThat(payload.getDescription()).isEqualTo("Giao thành công");
        assertThat(OffsetDateTime.parse(payload.getTime())).isNotNull();
        assertThat(result.getStatus()).isEqualTo("DELIVERED");
        assertThat(result.getGhnStatusLabel()).isEqualTo("Giao thành công");
    }

    @Test
    void simulate_normalisesStatusCase() {
        service.simulate(EMAIL, orderId, "  Delivering ");

        assertThat(capturePayload().getStatus()).isEqualTo("delivering");
    }

    @Test
    void simulate_allowsPackedOrder_soPickedAlsoCoversMissedHandover() {
        order.setStatus(OrderStatus.PACKED);

        service.simulate(EMAIL, orderId, "picked");

        assertThat(capturePayload().getDescription()).isEqualTo("GHN đã lấy hàng");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"cancel", "lost", "returned", "ready_to_pick"})
    void simulate_rejectsStatusesOutsideTheHappyPath(String status) {
        assertThatThrownBy(() -> service.simulate(EMAIL, orderId, status))
                .isInstanceOf(BadRequestException.class);

        verifyNoInteractions(ghnWebhookService);
    }

    @Test
    void simulate_rejectsModeratorOfAnotherWarehouse() {
        moderator.setWarehouse(Warehouse.builder().id(UUID.randomUUID()).build());

        assertThatThrownBy(() -> service.simulate(EMAIL, orderId, "delivered"))
                .isInstanceOf(ForbiddenException.class);

        verify(ghnWebhookService, never()).handleWebhook(any());
    }

    @Test
    void simulate_rejectsNonModerator() {
        moderator.setRole(Role.ADMIN);

        assertThatThrownBy(() -> service.simulate(EMAIL, orderId, "delivered"))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void simulate_rejectsOrderWithoutTrackingCode() {
        order.setGhnTrackingCode(null);

        assertThatThrownBy(() -> service.simulate(EMAIL, orderId, "delivered"))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((ConflictException) e).getCode())
                .isEqualTo("GHN_TRACKING_CODE_MISSING");

        verify(ghnWebhookService, never()).handleWebhook(any());
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"PACKED", "SHIPPING"}, mode = EnumSource.Mode.EXCLUDE)
    void simulate_rejectsOrderOutsideTransit(OrderStatus status) {
        order.setStatus(status);

        assertThatThrownBy(() -> service.simulate(EMAIL, orderId, "delivered"))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((ConflictException) e).getCode())
                .isEqualTo("ORDER_NOT_IN_TRANSIT");

        verify(ghnWebhookService, never()).handleWebhook(any());
    }
}
