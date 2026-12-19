package com.rehome.rehome.controller;

import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.exception.ForbiddenException;
import com.rehome.rehome.repository.OrderItemRepository;
import com.rehome.rehome.repository.OrderRepository;
import com.rehome.rehome.util.DemoWaybillSupport;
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
 * Trang phieu van don A5 du phong khi bat {@code app.demo.ghn-simulator-enabled=true}.
 * Yeu cau token HMAC-SHA256 hop le do {@code GET /orders/{id}/shipment-label} cap cho Moderator.
 */
@RestController
@RequestMapping("/demo/ghn-simulator")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.demo.ghn-simulator-enabled", havingValue = "true")
public class DemoWaybillController {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;

    @Value("${app.jwt.secret:demo-waybill-secret}")
    private String jwtSecret;

    @GetMapping(value = "/orders/{id}/{printPath:printA5|print80x80|print52x70}", produces = MediaType.TEXT_HTML_VALUE)
    @Transactional(readOnly = true)
    public String printOrderWaybill(
            @PathVariable UUID id,
            @PathVariable String printPath,
            @RequestParam(name = "token", required = false) String token) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng."));
        if (!DemoWaybillSupport.verifyToken(jwtSecret, order.getId(), order.getGhnTrackingCode(), token)) {
            throw new ForbiddenException("Token in phiếu vận đơn không hợp lệ.");
        }
        List<OrderItem> items = orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(id);
        return DemoWaybillSupport.renderOrderWaybillHtml(order, items, printPath);
    }
}
