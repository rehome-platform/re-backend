package com.rehome.rehome.controller;

import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.ReturnRequest;
import com.rehome.rehome.entity.marketplace.ShippingAddress;
import com.rehome.rehome.exception.ForbiddenException;
import com.rehome.rehome.repository.OrderItemRepository;
import com.rehome.rehome.repository.OrderRepository;
import com.rehome.rehome.repository.ReturnRequestRepository;
import com.rehome.rehome.repository.ShippingAddressRepository;
import com.rehome.rehome.util.GhnWaybillSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Trang phieu van don A5/80x80/52x70 du phong cho ca 3 chieu van chuyen khi bat
 * {@code app.demo.ghn-simulator-enabled=true}. Bat buoc token HMAC-SHA256 hop le.
 */
@RestController
@RequestMapping("/demo/ghn-simulator")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.demo.ghn-simulator-enabled", havingValue = "true")
public class DemoWaybillController {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ReturnRequestRepository returnRequestRepository;
    private final ShippingAddressRepository shippingAddressRepository;

    @Value("${app.jwt.secret:rehome-waybill-secret}")
    private String jwtSecret;

    @Value("${ghn.default-package.weight-grams:500}")
    private int defaultWeightGrams;

    @Value("${ghn.default-package.length-cm:30}")
    private int defaultLengthCm;

    @Value("${ghn.default-package.width-cm:20}")
    private int defaultWidthCm;

    @Value("${ghn.default-package.height-cm:10}")
    private int defaultHeightCm;

    @GetMapping(value = "/orders/{id}/{printPath:printA5|print80x80|print52x70}", produces = MediaType.TEXT_HTML_VALUE)
    @Transactional(readOnly = true)
    public String printOrderWaybill(
            @PathVariable UUID id,
            @PathVariable String printPath,
            @RequestParam(name = "token", required = false) String token) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng."));
        if (!GhnWaybillSupport.verifyToken(jwtSecret, GhnWaybillSupport.SCOPE_ORDER,
                order.getId(), order.getGhnTrackingCode(), token)) {
            throw new ForbiddenException("Token in phiếu vận đơn không hợp lệ.");
        }
        List<OrderItem> items = orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(id);
        return GhnWaybillSupport.renderWaybillHtml(
                GhnWaybillSupport.fromOrder(order, items, defaultWeightGrams, defaultLengthCm, defaultWidthCm, defaultHeightCm),
                printPath);
    }

    @GetMapping(
            value = "/returns/{id}/{direction:pickup|ship-back}/{printPath:printA5|print80x80|print52x70}",
            produces = MediaType.TEXT_HTML_VALUE)
    @Transactional(readOnly = true)
    public String printReturnWaybill(
            @PathVariable UUID id,
            @PathVariable String direction,
            @PathVariable String printPath,
            @RequestParam(name = "token", required = false) String token) {
        ReturnRequest returnRequest = returnRequestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu trả hàng."));
        boolean reshipment = "ship-back".equals(direction);
        String scope = reshipment ? GhnWaybillSupport.SCOPE_RETURN_SHIP_BACK : GhnWaybillSupport.SCOPE_RETURN_PICKUP;
        String code = reshipment ? returnRequest.getShipBackTrackingCode() : returnRequest.getGhnReturnTrackingCode();
        if (!GhnWaybillSupport.verifyToken(jwtSecret, scope, returnRequest.getId(), code, token)) {
            throw new ForbiddenException("Token in phiếu vận đơn không hợp lệ.");
        }
        List<OrderItem> items = orderItemRepository
                .findAllByOrder_IdWithProductOrderByIdAsc(returnRequest.getOrder().getId());
        GhnWaybillSupport.WaybillData data;
        if (reshipment) {
            ShippingAddress resolvedAddr = returnRequest.getShipBackAddressId() != null
                    ? shippingAddressRepository.findById(returnRequest.getShipBackAddressId()).orElse(null)
                    : null;
            data = GhnWaybillSupport.fromReturnShipBack(
                    returnRequest, items, resolvedAddr, defaultWeightGrams, defaultLengthCm, defaultWidthCm, defaultHeightCm);
        } else {
            data = GhnWaybillSupport.fromReturnPickup(
                    returnRequest, items, defaultWeightGrams, defaultLengthCm, defaultWidthCm, defaultHeightCm);
        }
        return GhnWaybillSupport.renderWaybillHtml(data, printPath);
    }
}
