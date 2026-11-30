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
import java.time.Instant;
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
    private final com.rehome.rehome.component.AuditLogger audit;
    private final OrderItemRepository items;
    private final GhnApi ghn;
    @Value("${ghn.token}") private String token;
    @Value("${ghn.shop-id}") private String shopId;
    @Value("${ghn.base-url}") private String baseUrl;
    @Value("${ghn.default-package.weight-grams:500}") private int weight;
    @Value("${ghn.default-package.length-cm:30}") private int length;
    @Value("${ghn.default-package.width-cm:20}") private int width;
    @Value("${ghn.default-package.height-cm:10}") private int height;

    @Transactional(readOnly = true)
    public ShipmentLabelResponse label(Account moderator, UUID id, boolean reshipment, String size) {
        ReturnRequest request = returns.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RETURN_REQUEST_NOT_FOUND));
        requireWarehouse(moderator, request);
        if (!reshipment && Boolean.TRUE.equals(request.getGhnFallbackUsed())) {
            throw new ConflictException("Vận đơn mô phỏng không có nhãn GHN để in.", "GHN_FALLBACK_LABEL_UNAVAILABLE");
        }
        String code = reshipment ? request.getGhnReshipTrackingCode() : request.getGhnReturnTrackingCode();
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

    @Transactional
    public ShipmentLabelResponse createReshipment(Account moderator, UUID id) {
        ReturnRequest request = returns.findByIdForUpdate(id)
                .orElseThrow(() -> new AppException(ErrorCode.RETURN_REQUEST_NOT_FOUND));
        requireWarehouse(moderator, request);
        if (request.getStatus() != ReturnRequestStatus.INVALID || request.getInvalidReturnChoice() != InvalidReturnChoice.SHIP_BACK
                || request.getPickedUpAt() != null) {
            throw new ConflictException("Chỉ gửi lại hàng trả không hợp lệ khi người mua đã chọn SHIP_BACK.", "RETURN_RESHIPMENT_NOT_ALLOWED");
        }
        if (StringUtils.hasText(request.getGhnReshipTrackingCode())) {
            return shipment(request);
        }
        if (request.getPickupDeadline() != null && !request.getPickupDeadline().isAfter(Instant.now())) {
            throw new ConflictException("Đã quá hạn nhận lại hàng trả.", "RETURN_PICKUP_EXPIRED");
        }
        Order order = request.getOrder();
        List<OrderItem> orderItems = items.findAllByOrder_Id(order.getId());
        if (orderItems.isEmpty()) throw new ConflictException("Đơn hàng không có sản phẩm để gửi lại.", "ORDER_ITEMS_EMPTY");
        Warehouse w = order.getWarehouse();
        GhnCreateOrderRequest body = GhnCreateOrderRequest.builder()
                .clientOrderCode("RS-" + request.getId())
                .fromName(w.getName()).fromPhone(w.getPhone()).fromAddress(w.getAddress())
                .fromWardName(w.getWardName()).fromProvinceName(w.getProvinceName())
                .fromDistrictName(Boolean.TRUE.equals(w.getIsNewAddress()) ? null : clean(w.getDistrictName()))
                .isNewFromAddress(Boolean.TRUE.equals(w.getIsNewAddress()))
                .toName(order.getShippingRecipientName()).toPhone(order.getShippingPhone())
                .toAddress(order.getShippingAddressDetail()).toWardName(order.getShippingWardName())
                .toProvinceName(order.getShippingProvinceName())
                .toDistrictName(Boolean.TRUE.equals(order.getShippingIsNewAddress()) ? null : clean(order.getShippingDistrictName()))
                .isNewToAddress(Boolean.TRUE.equals(order.getShippingIsNewAddress()))
                .weight(weight).length(length).width(width).height(height).serviceTypeId(2)
                // Invalid return: the buyer bears the freight, GHN collects from the recipient.
                .paymentTypeId(2).requiredNote("CHOXEMHANGKHONGTHU").codAmount(0)
                .orderValue(order.getSubtotal().intValue())
                .items(orderItems.stream().map(i -> GhnOrderItem.builder().code(i.getProduct().getId())
                        .name(i.getProduct().getName()).quantity(1).price(i.getPriceAtOrder().intValue()).build()).toList())
                .build();
        GhnCreateOrderResponse response;
        try {
            response = ghn.createOrder(token, shopId, body);
        } catch (RuntimeException e) {
            throw new GhnException("GHN_ERROR: không thể tạo vận đơn gửi lại. Vui lòng thử lại.");
        }
        if (response == null || response.getData() == null || !StringUtils.hasText(response.getData().getOrderCode())) {
            throw new GhnException("GHN_ERROR: không nhận được mã vận đơn gửi lại.");
        }
        request.setGhnReshipTrackingCode(response.getData().getOrderCode());
        request.setReshipCreatedAt(Instant.now());
        returns.save(request);
        audit.logOperation(moderator, "CREATE_RETURN_RESHIPMENT", "RETURN_REQUEST", id, "CREATED");
        return shipment(request);
    }

    private ShipmentLabelResponse shipment(ReturnRequest request) {
        return ShipmentLabelResponse.builder().id(request.getId().toString())
                .ghnTrackingCode(request.getGhnReshipTrackingCode()).build();
    }
    private void requireWarehouse(Account moderator, ReturnRequest request) {
        if (moderator == null || moderator.getRole() != Role.MODERATOR || moderator.getWarehouse() == null
                || !moderator.getWarehouse().getId().equals(request.getOrder().getWarehouse().getId())) {
            throw new ForbiddenException("Yêu cầu trả hàng không thuộc kho bạn quản lý.");
        }
    }
    private String clean(String value) { return StringUtils.hasText(value) ? value.strip() : null; }
}
