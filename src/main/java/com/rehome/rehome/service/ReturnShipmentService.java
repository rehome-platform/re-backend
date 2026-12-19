package com.rehome.rehome.service;

import com.rehome.rehome.client.GhnApi;
import com.rehome.rehome.dto.request.*;
import com.rehome.rehome.dto.response.*;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.*;
import com.rehome.rehome.entity.marketplace.*;
import com.rehome.rehome.exception.*;
import com.rehome.rehome.repository.*;
import com.rehome.rehome.util.GhnWaybillSupport;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** Real GHN labels for the two different directions of a return. No demo tracking code is printable. */
@Service @RequiredArgsConstructor
public class ReturnShipmentService {
    private final ReturnRequestRepository returns;
    private final ReturnShipBackService shipBack;
    private final GhnApi ghn;
    @Value("${ghn.token}") private String token;
    @Value("${ghn.shop-id}") private String shopId;
    @Value("${ghn.base-url}") private String baseUrl;
    @Value("${app.demo.ghn-simulator-enabled:false}") private boolean ghnDemoFallbackEnabled;
    @Value("${app.jwt.secret:rehome-waybill-secret}") private String jwtSecret;
    @Transactional(readOnly = true)
    public ShipmentLabelResponse label(Account moderator, UUID id, boolean reshipment, String size) {
        ReturnRequest request = returns.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RETURN_REQUEST_NOT_FOUND));
        requireWarehouse(moderator, request);
        if (!reshipment && Boolean.TRUE.equals(request.getGhnFallbackUsed()) && !ghnDemoFallbackEnabled) {
            throw new ConflictException("Vận đơn mô phỏng không có nhãn GHN để in.", "GHN_FALLBACK_LABEL_UNAVAILABLE");
        }
        String code = reshipment ? request.getShipBackTrackingCode() : request.getGhnReturnTrackingCode();
        if (!StringUtils.hasText(code)) {
            throw new ConflictException("Chưa có vận đơn thật cho chiều vận chuyển này.", "SHIPMENT_NOT_CREATED");
        }
        code = code.trim();
        String normalized = size == null ? "A5" : size.strip().toUpperCase(Locale.ROOT);
        String printPath = switch (normalized) {
            case "A5" -> "printA5";
            case "80X80" -> "print80x80";
            case "52X70" -> "print52x70";
            default -> throw new BadRequestException("Khổ giấy không hợp lệ (A5, 80x80, 52x70).");
        };
        String responseSize = normalized.equals("A5") ? "A5" : normalized.toLowerCase(Locale.ROOT);
        if (GhnWaybillSupport.isFallbackTrackingCode(code)) {
            if (!ghnDemoFallbackEnabled) {
                throw new ConflictException("Chưa có vận đơn thật cho chiều vận chuyển này.", "SHIPMENT_NOT_CREATED");
            }
            return ShipmentLabelResponse.builder().id(id.toString()).ghnTrackingCode(code)
                    .size(responseSize)
                    .printUrl(GhnWaybillSupport.buildReturnPrintUrl(id, reshipment, code, printPath, jwtSecret)).build();
        }
        GhnGenTokenResponse response = null;
        try {
            response = ghn.genPrintToken(token, shopId, GhnGenTokenRequest.builder().orderCodes(List.of(code)).build());
        } catch (RuntimeException e) {
            if (!ghnDemoFallbackEnabled) {
                throw new GhnException("GHN_ERROR: không thể lấy nhãn vận đơn, vui lòng thử lại.");
            }
        }
        if (response == null || response.getData() == null || !StringUtils.hasText(response.getData().getToken())) {
            if (ghnDemoFallbackEnabled) {
                return ShipmentLabelResponse.builder().id(id.toString()).ghnTrackingCode(code)
                        .size(responseSize)
                        .printUrl(GhnWaybillSupport.buildReturnPrintUrl(id, reshipment, code, printPath, jwtSecret)).build();
            }
            throw new GhnException("GHN_ERROR: không nhận được token in nhãn.");
        }
        String host = baseUrl.replaceAll("/shiip/public-api/?$", "");
        return ShipmentLabelResponse.builder().id(id.toString()).ghnTrackingCode(code)
                .size(responseSize)
                .printUrl(host + "/a5/public-api/" + printPath + "?token="
                        + URLEncoder.encode(response.getData().getToken(), StandardCharsets.UTF_8)).build();
    }

    public ShipmentLabelResponse createReshipment(Account moderator, UUID id) {
        // Reuse the current ship-back transaction, tracking code and webhook lifecycle.
        var response = shipBack.ship(moderator, id);
        return ShipmentLabelResponse.builder().id(id.toString())
                .ghnTrackingCode(response.getShipBackTrackingCode()).build();
    }
    private void requireWarehouse(Account moderator, ReturnRequest request) {
        if (moderator == null || moderator.getRole() != Role.MODERATOR || moderator.getWarehouse() == null
                || !moderator.getWarehouse().getId().equals(request.getOrder().getWarehouse().getId())) {
            throw new ForbiddenException("Yêu cầu trả hàng không thuộc kho bạn quản lý.");
        }
    }
}
