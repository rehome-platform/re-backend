package com.rehome.rehome.service;

import com.rehome.rehome.client.GhnApi;
import com.rehome.rehome.dto.request.*;
import com.rehome.rehome.dto.response.*;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.*;
import com.rehome.rehome.entity.marketplace.*;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.exception.*;
import com.rehome.rehome.repository.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReturnShipmentServiceTest {
    @Mock com.rehome.rehome.component.AuditLogger audit;
    @Mock ReturnRequestRepository returns; @Mock OrderItemRepository items; @Mock GhnApi ghn;
    @InjectMocks ReturnShipmentService service;
    Account moderator; ReturnRequest request; Order order;
    @BeforeEach void setup() {
        var w=Warehouse.builder().id(UUID.randomUUID()).name("Kho").isNewAddress(true).build();
        moderator=Account.builder().id(UUID.randomUUID()).role(Role.MODERATOR).warehouse(w).build();
        order=Order.builder().id(UUID.randomUUID()).warehouse(w).subtotal(new BigDecimal("200000"))
                .shippingRecipientName("Người mua").shippingPhone("0900000000").shippingIsNewAddress(true).build();
        request=ReturnRequest.builder().id(UUID.randomUUID()).order(order).status(ReturnRequestStatus.INVALID)
                .invalidReturnChoice(InvalidReturnChoice.SHIP_BACK).pickupDeadline(Instant.now().plusSeconds(3600))
                .ghnReturnTrackingCode("RT-REAL").build();
        ReflectionTestUtils.setField(service,"baseUrl","https://dev-online-gateway.ghn.vn/shiip/public-api");
        ReflectionTestUtils.setField(service,"token","test-token");
        ReflectionTestUtils.setField(service,"shopId","123");
    }
    void found() { when(returns.findById(request.getId())).thenReturn(Optional.of(request)); }
    void locked() { when(returns.findByIdForUpdate(request.getId())).thenReturn(Optional.of(request)); }
    void printable() {
        var response=mock(GhnGenTokenResponse.class,RETURNS_DEEP_STUBS);
        when(response.getData().getToken()).thenReturn("t+1");
        when(ghn.genPrintToken(anyString(),anyString(),any())).thenReturn(response);
    }
    @Test void twoDirectionsUseDifferentTrackingCodes() {
        found();printable();request.setGhnReshipTrackingCode("RS-REAL");
        assertThat(service.label(moderator,request.getId(),false,"A5").getGhnTrackingCode()).isEqualTo("RT-REAL");
        var response=service.label(moderator,request.getId(),true,"80x80");
        assertThat(response.getGhnTrackingCode()).isEqualTo("RS-REAL");
        assertThat(response.getPrintUrl()).contains("/print80x80?token=t%2B1");
        var captor=ArgumentCaptor.forClass(GhnGenTokenRequest.class);
        verify(ghn,times(2)).genPrintToken(anyString(),anyString(),captor.capture());
        assertThat(captor.getAllValues().get(0).getOrderCodes()).containsExactly("RT-REAL");
        assertThat(captor.getAllValues().get(1).getOrderCodes()).containsExactly("RS-REAL");
        verify(returns,never()).save(any());
    }
    @Test void wrongWarehouseCannotPrint() {
        found();moderator.setWarehouse(Warehouse.builder().id(UUID.randomUUID()).build());
        assertThatThrownBy(()->service.label(moderator,request.getId(),false,"A5"))
                .isInstanceOf(ForbiddenException.class);verifyNoInteractions(ghn);
    }
    @Test void demoShipmentCannotBePrinted() {
        found();request.setGhnFallbackUsed(true);
        assertThatThrownBy(()->service.label(moderator,request.getId(),false,"A5"))
                .isInstanceOf(ConflictException.class);verifyNoInteractions(ghn);
    }
    @Test void missingReshipmentDoesNotFallBackToInboundLabel() {
        found();
        assertThatThrownBy(()->service.label(moderator,request.getId(),true,"A5"))
                .isInstanceOf(ConflictException.class);verifyNoInteractions(ghn);
    }
    @Test void invalidPaperSizeDoesNotCallGhn() {
        found();assertThatThrownBy(()->service.label(moderator,request.getId(),false,"A4"))
                .isInstanceOf(BadRequestException.class);verifyNoInteractions(ghn);
    }
    @Test void missingPrintTokenReturnsClearGhnFailure() {
        found();when(ghn.genPrintToken(anyString(),anyString(),any())).thenReturn(null);
        assertThatThrownBy(()->service.label(moderator,request.getId(),false,"A5"))
                .isInstanceOf(GhnException.class);
    }
    @Test void reshipmentIsIdempotentRecipientPaysAndCodIsZero() {
        locked();
        var product=Product.builder().id("SKU-1").name("Áo").build();
        when(items.findAllByOrder_Id(order.getId())).thenReturn(List.of(OrderItem.builder()
                .product(product).priceAtOrder(new BigDecimal("200000")).build()));
        var response=mock(GhnCreateOrderResponse.class,RETURNS_DEEP_STUBS);
        when(response.getData().getOrderCode()).thenReturn("RS-NEW");
        when(ghn.createOrder(anyString(),anyString(),any())).thenReturn(response);
        assertThat(service.createReshipment(moderator,request.getId()).getGhnTrackingCode()).isEqualTo("RS-NEW");
        service.createReshipment(moderator,request.getId());
        var body=ArgumentCaptor.forClass(GhnCreateOrderRequest.class);
        verify(ghn,times(1)).createOrder(anyString(),anyString(),body.capture());
        assertThat(body.getValue().getClientOrderCode()).isEqualTo("RS-"+request.getId());
        assertThat(body.getValue().getPaymentTypeId()).isEqualTo(2);
        assertThat(body.getValue().getCodAmount()).isZero();
        assertThat(body.getValue().getToDistrictName()).isNull();
        assertThat(request.getReshipCreatedAt()).isNotNull();verify(returns,times(1)).save(request);
        assertThat(request.getGhnReturnTrackingCode()).isEqualTo("RT-REAL");
    }
    @Test void pickupChoiceCannotCreateReshipment() {
        locked();request.setInvalidReturnChoice(InvalidReturnChoice.WAREHOUSE_PICKUP);
        assertThatThrownBy(()->service.createReshipment(moderator,request.getId())).isInstanceOf(ConflictException.class);
        verifyNoInteractions(ghn,items);
    }
    @Test void expiredPickupCannotCreateReshipment() {
        locked();request.setPickupDeadline(Instant.now().minusSeconds(1));
        assertThatThrownBy(()->service.createReshipment(moderator,request.getId())).isInstanceOf(ConflictException.class);
        verifyNoInteractions(ghn,items);
    }
    @Test void failedGhnCreateDoesNotSaveFakeCode() {
        locked();var product=Product.builder().id("SKU-1").name("Áo").build();
        when(items.findAllByOrder_Id(order.getId())).thenReturn(List.of(OrderItem.builder()
                .product(product).priceAtOrder(BigDecimal.TEN).build()));
        when(ghn.createOrder(anyString(),anyString(),any())).thenThrow(new RuntimeException("timeout"));
        assertThatThrownBy(()->service.createReshipment(moderator,request.getId())).isInstanceOf(GhnException.class);
        assertThat(request.getGhnReshipTrackingCode()).isNull();verify(returns,never()).save(any());
    }
}
