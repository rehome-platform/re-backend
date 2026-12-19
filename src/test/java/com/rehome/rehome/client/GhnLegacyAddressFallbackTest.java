package com.rehome.rehome.client;

import com.rehome.rehome.dto.request.GhnCalculateFeeRequest;
import com.rehome.rehome.dto.request.GhnCreateOrderRequest;
import com.rehome.rehome.dto.response.GhnCalculateFeeResponse;
import com.rehome.rehome.dto.response.GhnCreateOrderResponse;
import com.rehome.rehome.dto.response.GhnFeeData;
import com.rehome.rehome.dto.response.GhnLegacyDistrict;
import com.rehome.rehome.dto.response.GhnLegacyProvince;
import com.rehome.rehome.dto.response.GhnLegacyWard;
import com.rehome.rehome.dto.response.GhnMasterDataResponse;
import com.rehome.rehome.dto.response.GhnOrderData;
import com.rehome.rehome.entity.marketplace.ShippingAddress;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.service.AddressUnitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GhnLegacyAddressFallbackTest {

    @Mock
    private GhnApi ghnApi;

    @Mock
    private AddressUnitService addressUnitService;

    private GhnLegacyAddressFallback fallback;

    @BeforeEach
    void setUp() {
        fallback = new GhnLegacyAddressFallback(ghnApi);
    }

    private static GhnCreateOrderRequest sampleNewAddressRequest(String toProvince, String toWard) {
        return GhnCreateOrderRequest.builder()
                .clientOrderCode("order-123")
                .fromName("Điểm ký gửi ReHome TP.HCM")
                .fromPhone("02838225566")
                .fromAddress("123 Nguyễn Thị Thập, Phường Tân Mỹ")
                .fromWardName("Phường Tân Mỹ")
                .fromProvinceName("Hồ Chí Minh")
                .isNewFromAddress(true)
                .toName("Nguyễn Văn An")
                .toPhone("0900000011")
                .toAddress("12 Nguyễn Huệ")
                .toWardName(toWard)
                .toProvinceName(toProvince)
                .isNewToAddress(true)
                .weight(500)
                .length(30)
                .width(20)
                .height(10)
                .serviceTypeId(2)
                .paymentTypeId(1)
                .requiredNote("CHOXEMHANGKHONGTHU")
                .codAmount(0)
                .orderValue(120000)
                .build();
    }

    private static GhnCreateOrderResponse okOrder(String code) {
        GhnOrderData data = new GhnOrderData();
        data.setOrderCode(code);
        GhnCreateOrderResponse resp = new GhnCreateOrderResponse();
        resp.setCode(200);
        resp.setData(data);
        return resp;
    }

    private static <T> GhnMasterDataResponse<T> masterData(List<T> items) {
        GhnMasterDataResponse<T> resp = new GhnMasterDataResponse<>();
        resp.setCode(200);
        resp.setData(items);
        return resp;
    }

    @Test
    void createOrderWithFallback_returnsDirectlyWhen2LevelSucceeds() {
        GhnCreateOrderRequest req = sampleNewAddressRequest("Hồ Chí Minh", "Phường Sài Gòn");
        when(ghnApi.createOrder("tok", "shop", req)).thenReturn(okOrder("GHN-2CAP"));

        GhnCreateOrderResponse res = fallback.createOrderWithFallback("tok", "shop", req);

        assertThat(res.getData().getOrderCode()).isEqualTo("GHN-2CAP");
        verify(ghnApi, times(1)).createOrder(eq("tok"), eq("shop"), any());
        verifyNoMoreInteractions(ghnApi);
    }

    @Test
    void createOrderWithFallback_retriesWith3LevelOnSendWardInvalid_usingCuratedHints() {
        GhnCreateOrderRequest req = sampleNewAddressRequest("Hồ Chí Minh", "Phường Sài Gòn");
        when(ghnApi.createOrder(eq("tok"), eq("shop"), any()))
                .thenThrow(new RuntimeException("[400 Bad Request] SEND_WARD_IS_INVALID: phường/xã người gửi mới không tồn tại"))
                .thenReturn(okOrder("LY37MM"));
        when(ghnApi.getLegacyProvinces("tok", "shop")).thenReturn(masterData(List.of(
                new GhnLegacyProvince(202, "Hồ Chí Minh", List.of("TP. Hồ Chí Minh", "HCM")))));
        when(ghnApi.getLegacyDistricts("tok", "shop", 202)).thenReturn(masterData(List.of(
                new GhnLegacyDistrict(1442, "Quận 1", List.of("Q1"), 3),
                new GhnLegacyDistrict(1449, "Quận 7", List.of("Q7"), 3))));
        when(ghnApi.getLegacyWards("tok", "shop", 1449)).thenReturn(masterData(List.of(
                new GhnLegacyWard("20709", "Phường Tân Quy", List.of("Tân Quy"), 3))));
        when(ghnApi.getLegacyWards("tok", "shop", 1442)).thenReturn(masterData(List.of(
                new GhnLegacyWard("20101", "Phường Bến Nghé", List.of("Bến Nghé"), 3))));

        GhnCreateOrderResponse res = fallback.createOrderWithFallback("tok", "shop", req);

        assertThat(res.getData().getOrderCode()).isEqualTo("LY37MM");
        ArgumentCaptor<GhnCreateOrderRequest> captor = ArgumentCaptor.forClass(GhnCreateOrderRequest.class);
        verify(ghnApi, times(2)).createOrder(eq("tok"), eq("shop"), captor.capture());

        GhnCreateOrderRequest retried = captor.getAllValues().get(1);
        assertThat(retried.getIsNewFromAddress()).isFalse();
        assertThat(retried.getFromProvinceName()).isEqualTo("Hồ Chí Minh");
        assertThat(retried.getFromDistrictName()).isEqualTo("Quận 7");
        assertThat(retried.getFromWardName()).isEqualTo("Phường Tân Quy");
        assertThat(retried.getIsNewToAddress()).isFalse();
        assertThat(retried.getToProvinceName()).isEqualTo("Hồ Chí Minh");
        assertThat(retried.getToDistrictName()).isEqualTo("Quận 1");
        assertThat(retried.getToWardName()).isEqualTo("Phường Bến Nghé");
        assertThat(retried.getToAddress()).contains("12 Nguyễn Huệ").contains("Phường Sài Gòn");
        assertThat(retried.getClientOrderCode()).isEqualTo("order-123");
    }

    @Test
    void createOrderWithFallback_dynamicallyResolvesAnyProvinceAndSkipsDisabledOrSpecialDistricts() {
        GhnCreateOrderRequest req = sampleNewAddressRequest("Huế", "Phường Thuận Hóa");
        when(ghnApi.createOrder(eq("tok"), eq("shop"), any()))
                .thenThrow(new RuntimeException("FROM_ADDRESS_CONVERT_FAIL"))
                .thenReturn(okOrder("GHN-HUE"));
        when(ghnApi.getLegacyProvinces("tok", "shop")).thenReturn(masterData(List.of(
                new GhnLegacyProvince(202, "Hồ Chí Minh", List.of("HCM")),
                new GhnLegacyProvince(214, "Thừa Thiên Huế", List.of("Huế", "Hue")))));
        when(ghnApi.getLegacyDistricts("tok", "shop", 202)).thenReturn(masterData(List.of(
                new GhnLegacyDistrict(1449, "Quận 7", List.of(), 3))));
        when(ghnApi.getLegacyWards("tok", "shop", 1449)).thenReturn(masterData(List.of(
                new GhnLegacyWard("20709", "Phường Tân Quy", List.of(), 3))));
        when(ghnApi.getLegacyDistricts("tok", "shop", 214)).thenReturn(masterData(List.of(
                new GhnLegacyDistrict(9991, "Quận Đặc Biệt", List.of(), 3),
                new GhnLegacyDistrict(9992, "Huyện Đóng Cửa", List.of(), 0),
                new GhnLegacyDistrict(1526, "Thành phố Huế", List.of(), 3))));
        when(ghnApi.getLegacyWards("tok", "shop", 1526)).thenReturn(masterData(List.of(
                new GhnLegacyWard("330101", "Phường Phú Nhuận", List.of(), 3))));

        GhnCreateOrderResponse res = fallback.createOrderWithFallback("tok", "shop", req);

        assertThat(res.getData().getOrderCode()).isEqualTo("GHN-HUE");
        ArgumentCaptor<GhnCreateOrderRequest> captor = ArgumentCaptor.forClass(GhnCreateOrderRequest.class);
        verify(ghnApi, times(2)).createOrder(eq("tok"), eq("shop"), captor.capture());

        GhnCreateOrderRequest retried = captor.getAllValues().get(1);
        assertThat(retried.getToProvinceName()).isEqualTo("Thừa Thiên Huế");
        assertThat(retried.getToDistrictName()).isEqualTo("Thành phố Huế");
        assertThat(retried.getToWardName()).isEqualTo("Phường Phú Nhuận");
    }

    @Test
    void createOrderWithFallback_doesNotRetryOnTimeoutOrNetworkErrors() {
        GhnCreateOrderRequest req = sampleNewAddressRequest("Hồ Chí Minh", "Phường Sài Gòn");
        when(ghnApi.createOrder(eq("tok"), eq("shop"), any()))
                .thenThrow(new RuntimeException("Connect timed out executing POST"));

        assertThatThrownBy(() -> fallback.createOrderWithFallback("tok", "shop", req))
                .hasMessageContaining("Connect timed out");
        verify(ghnApi, times(1)).createOrder(eq("tok"), eq("shop"), any());
        verifyNoMoreInteractions(ghnApi);
    }

    @Test
    void feeCalculator_retriesWithLegacyDistrictAndWardCodesWhen2LevelFeeFails() {
        GhnShippingFeeCalculator calculator = new GhnShippingFeeCalculator(ghnApi, addressUnitService);
        ReflectionTestUtils.setField(calculator, "ghnLegacyAddressFallback", fallback);
        ReflectionTestUtils.setField(calculator, "ghnToken", "tok");
        ReflectionTestUtils.setField(calculator, "ghnShopId", "shop");
        ReflectionTestUtils.setField(calculator, "defaultPackageWeightGrams", 500);
        ReflectionTestUtils.setField(calculator, "defaultPackageLengthCm", 30);
        ReflectionTestUtils.setField(calculator, "defaultPackageWidthCm", 20);
        ReflectionTestUtils.setField(calculator, "defaultPackageHeightCm", 10);
        ReflectionTestUtils.setField(calculator, "fallbackFee", new BigDecimal("25000"));

        Warehouse warehouse = Warehouse.builder().id(UUID.randomUUID())
                .address("123 Nguyễn Thị Thập").wardName("Phường Tân Mỹ").wardCode("1003535")
                .provinceName("Hồ Chí Minh").isNewAddress(true).build();
        ShippingAddress address = ShippingAddress.builder()
                .addressDetail("12 Nguyễn Huệ").wardName("Phường Sài Gòn").wardCode("1003506")
                .provinceName("Hồ Chí Minh").build();

        GhnFeeData feeData = new GhnFeeData();
        feeData.setTotal(20900);
        GhnCalculateFeeResponse okFee = new GhnCalculateFeeResponse();
        okFee.setCode(200);
        okFee.setData(feeData);

        when(ghnApi.calculateFee(eq("tok"), eq("shop"), any()))
                .thenThrow(new RuntimeException("400 Bad Request: corev2_tenant_order_calculate_fee"))
                .thenReturn(okFee);
        when(ghnApi.getLegacyProvinces("tok", "shop")).thenReturn(masterData(List.of(
                new GhnLegacyProvince(202, "Hồ Chí Minh", List.of()))));
        when(ghnApi.getLegacyDistricts("tok", "shop", 202)).thenReturn(masterData(List.of(
                new GhnLegacyDistrict(1442, "Quận 1", List.of(), 3),
                new GhnLegacyDistrict(1449, "Quận 7", List.of(), 3))));
        when(ghnApi.getLegacyWards("tok", "shop", 1449)).thenReturn(masterData(List.of(
                new GhnLegacyWard("20709", "Phường Tân Quy", List.of(), 3))));
        when(ghnApi.getLegacyWards("tok", "shop", 1442)).thenReturn(masterData(List.of(
                new GhnLegacyWard("20101", "Phường Bến Nghé", List.of(), 3))));

        BigDecimal fee = calculator.calculate(warehouse, address);

        assertThat(fee).isEqualTo(new BigDecimal("20900"));
        ArgumentCaptor<GhnCalculateFeeRequest> captor = ArgumentCaptor.forClass(GhnCalculateFeeRequest.class);
        verify(ghnApi, times(2)).calculateFee(eq("tok"), eq("shop"), captor.capture());
        GhnCalculateFeeRequest legacyReq = captor.getAllValues().get(1);
        assertThat(legacyReq.getFromDistrictId()).isEqualTo(1449);
        assertThat(legacyReq.getFromWardCode()).isEqualTo("20709");
        assertThat(legacyReq.getToDistrictId()).isEqualTo(1442);
        assertThat(legacyReq.getToWardCode()).isEqualTo("20101");
    }
}
