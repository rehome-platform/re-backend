package com.rehome.rehome.service;

import com.rehome.rehome.client.GhnApi;
import com.rehome.rehome.dto.request.*;
import com.rehome.rehome.dto.response.*;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.*;
import com.rehome.rehome.entity.marketplace.*;
import com.rehome.rehome.exception.*;
import com.rehome.rehome.repository.*;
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
    @Transactional(readOnly = true)
    public ShipmentLabelResponse label(Account moderator, UUID id, boolean reshipment, String size) {
        ReturnRequest request = returns.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RETURN_REQUEST_NOT_FOUND));
        requireWarehouse(moderator, request);
        if (!reshipment && Boolean.TRUE.equals(request.getGhnFallbackUsed())) {
            throw new ConflictException("Vận đơn mô phỏng không có nhãn GHN để in.", "GHN_FALLBACK_LABEL_UNAVAILABLE");
        }
        String code = reshipment ? request.getShipBackTrackingCode() : request.getGhnReturnTrackingCode();
        if (!StringUtils.hasText(code) || code.startsWith("LOCAL-")) {
            throw new ConflictException("Chưa có vận đơn thật cho chiều vận chuyển này.", "SHIPMENT_NOT_CREATED");
        }
        String normalized = size == null ? "A5" : size.strip().toUpperCase(Locale.ROOT);
        String printPath = switch (normalized) {
            case "A5" -> "printA5";
            case "80X80" -> "print80x80";
            case "52X70" -> "print52x70";
            default -> throw new BadRequestException("Khổ giấy không hợp lệ (A5, 80x80, 52x70).");
        };
        GhnGenTokenResponse response;
        try {
            response = ghn.genPrintToken(token, shopId, GhnGenTokenRequest.builder().orderCodes(List.of(code)).build());
        } catch (RuntimeException e) {
            throw new GhnException("GHN_ERROR: không thể lấy nhãn vận đơn, vui lòng thử lại.");
        }
        if (response == null || response.getData() == null || !StringUtils.hasText(response.getData().getToken())) {
            throw new GhnException("GHN_ERROR: không nhận được token in nhãn.");
        }
        String host = baseUrl.replaceAll("/shiip/public-api/?$", "");
        return ShipmentLabelResponse.builder().id(id.toString()).ghnTrackingCode(code)
                .size(normalized.equals("A5") ? "A5" : normalized.toLowerCase(Locale.ROOT))
                .printUrl(host + "/a5/public-api/" + printPath + "?token="
                        + URLEncoder.encode(response.getData().getToken(), StandardCharsets.UTF_8)).build();
    }

    public ShipmentLabelResponse createReshipment(Account moderator, UUID id) {
        // Reuse the current ship-back transaction, tracking code and webhook lifecycle.
        var response = shipBack.shipWithRecipientFee(moderator, id);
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
