package com.rehome.rehome.client;

import com.rehome.rehome.dto.request.GhnCalculateFeeRequest;
import com.rehome.rehome.dto.request.GhnCreateOrderRequest;
import com.rehome.rehome.dto.request.GhnGenTokenRequest;
import com.rehome.rehome.dto.response.GhnGenTokenResponse;
import com.rehome.rehome.dto.response.GhnCalculateFeeResponse;
import com.rehome.rehome.dto.response.GhnCreateOrderResponse;
import com.rehome.rehome.dto.response.GhnLegacyDistrict;
import com.rehome.rehome.dto.response.GhnLegacyProvince;
import com.rehome.rehome.dto.response.GhnLegacyWard;
import com.rehome.rehome.dto.response.GhnMasterDataResponse;
import com.rehome.rehome.dto.response.GhnNewProvince;
import com.rehome.rehome.dto.response.GhnNewWard;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "ghn", url = "${ghn.base-url}")
public interface GhnApi {

    @PostMapping("/v2/shipping-order/create")
    GhnCreateOrderResponse createOrder(
            @RequestHeader("Token") String token,
            @RequestHeader("ShopId") String shopId,
            @RequestBody GhnCreateOrderRequest request);

    @PostMapping("/v2/a5/gen-token")
    GhnGenTokenResponse genPrintToken(
            @RequestHeader("Token") String token,
            @RequestHeader("ShopId") String shopId,
            @RequestBody GhnGenTokenRequest request);

    @PostMapping("/v2/shipping-order/fee")
    GhnCalculateFeeResponse calculateFee(
            @RequestHeader("Token") String token,
            @RequestHeader("ShopId") String shopId,
            @RequestBody GhnCalculateFeeRequest request);

    @GetMapping("/v3/master-data/province/all")
    GhnMasterDataResponse<GhnNewProvince> getProvinces(
            @RequestHeader("Token") String token,
            @RequestHeader("ShopId") String shopId,
            @RequestParam("offset") int offset,
            @RequestParam("limit") int limit);

    @GetMapping("/v3/master-data/ward/all-by-province-id")
    GhnMasterDataResponse<GhnNewWard> getWards(
            @RequestHeader("Token") String token,
            @RequestHeader("ShopId") String shopId,
            @RequestParam("province_id") int provinceId,
            @RequestParam("offset") int offset,
            @RequestParam("limit") int limit);

    @GetMapping("/master-data/province")
    GhnMasterDataResponse<GhnLegacyProvince> getLegacyProvinces(
            @RequestHeader("Token") String token,
            @RequestHeader("ShopId") String shopId);

    @GetMapping("/master-data/district")
    GhnMasterDataResponse<GhnLegacyDistrict> getLegacyDistricts(
            @RequestHeader("Token") String token,
            @RequestHeader("ShopId") String shopId,
            @RequestParam("province_id") int provinceId);

    @GetMapping("/master-data/ward")
    GhnMasterDataResponse<GhnLegacyWard> getLegacyWards(
            @RequestHeader("Token") String token,
            @RequestHeader("ShopId") String shopId,
            @RequestParam("district_id") int districtId);
}
