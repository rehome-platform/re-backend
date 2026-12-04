package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.dto.request.GhnWebhookPayload;
import com.rehome.rehome.dto.response.SimulateGhnStatusResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.OrderStatus;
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
import com.rehome.rehome.service.GhnSimulatorService;
import com.rehome.rehome.service.GhnWebhookService;
import com.rehome.rehome.util.GhnStatusLabels;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dựng đúng payload GHN sẽ gửi rồi đưa vào {@link GhnWebhookService#handleWebhook} — không có
 * logic chuyển trạng thái riêng, nên kết quả demo giống hệt khi GHN gọi webhook thật.
 * Ba chiều vận chuyển: đơn mua (kho → người mua), hàng trả (người mua → kho) và
 * gửi lại hàng trả không hợp lệ (kho → người mua).
 */
@Service
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.demo.ghn-simulator-enabled", havingValue = "true")
public class GhnSimulatorServiceImpl implements GhnSimulatorService {

    /** Đơn mua: chỉ các bước giao thành công; huỷ / thất lạc (hoàn tiền) không mở cho nút demo. */
    static final Set<String> ALLOWED_STATUSES = Set.of("picked", "delivering", "delivered");

    /** Hàng trả về kho: GHN lấy hàng từ người mua, rồi giao tới điểm ký gửi. Thất lạc (hoàn tiền) không mở. */
    static final Map<String, String> RETURN_PICKUP_LABELS = Map.of(
            "picked", "GHN đã lấy hàng trả từ người mua",
            "delivered", "Hàng trả đã về điểm ký gửi");

    /** Gửi lại hàng trả không hợp lệ: giao được cho người mua, hoặc thất bại và hoàn về kho. */
    static final Map<String, String> SHIP_BACK_LABELS = Map.of(
            "delivered", "Đã giao lại hàng cho người mua",
            "returned", "Giao lại thất bại, hàng hoàn về điểm ký gửi");

    private static final Set<OrderStatus> SIMULATABLE_ORDER_STATUSES = Set.of(OrderStatus.PACKED, OrderStatus.SHIPPING);
    private static final Set<ReturnRequestStatus> SIMULATABLE_RETURN_STATUSES =
            Set.of(ReturnRequestStatus.APPROVED, ReturnRequestStatus.SHIPPED_BACK);

    private final AccountRepository accountRepository;
    private final OrderRepository orderRepository;
    private final ReturnRequestRepository returnRequestRepository;
    private final GhnWebhookService ghnWebhookService;

    @Override
    @Transactional
    public SimulateGhnStatusResponse simulate(String moderatorEmail, UUID orderId, String ghnStatus) {
        String status = normalize(ghnStatus);
        if (!ALLOWED_STATUSES.contains(status)) {
            throw new BadRequestException("Trạng thái giả lập không hợp lệ. Chỉ nhận: picked, delivering, delivered.");
        }

        Account moderator = loadModerator(moderatorEmail);
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng."));
        requireSameWarehouse(moderator, order.getWarehouse());

        if (!StringUtils.hasText(order.getGhnTrackingCode())) {
            throw new ConflictException("Đơn chưa có mã vận đơn GHN.", "GHN_TRACKING_CODE_MISSING");
        }
        if (!SIMULATABLE_ORDER_STATUSES.contains(order.getStatus())) {
            throw new ConflictException("Đơn không còn ở bước vận chuyển nên không giả lập GHN được.",
                    "ORDER_NOT_IN_TRANSIT");
        }

        String label = GhnStatusLabels.of(status);
        fire(moderatorEmail, "đơn " + order.getOrderNo(), order.getGhnTrackingCode(), status, label);

        return SimulateGhnStatusResponse.builder()
                .orderId(order.getId().toString())
                .orderNo(order.getOrderNo())
                .status(order.getStatus().name())
                .ghnStatus(status)
                .ghnStatusLabel(label)
                .handedOverAt(order.getHandedOverAt())
                .deliveredAt(order.getDeliveredAt())
                .autoCompleteDeadline(order.getAutoCompleteDeadline())
                .returnDeadline(order.getReturnDeadline())
                .build();
    }

    @Override
    @Transactional
    public SimulateGhnStatusResponse simulateReturnPickup(String moderatorEmail, UUID returnRequestId, String ghnStatus) {
        String status = normalize(ghnStatus);
        if (!RETURN_PICKUP_LABELS.containsKey(status)) {
            throw new BadRequestException("Trạng thái giả lập không hợp lệ. Chỉ nhận: picked, delivered.");
        }

        Account moderator = loadModerator(moderatorEmail);
        ReturnRequest returnRequest = loadReturn(returnRequestId);
        requireSameWarehouse(moderator, returnRequest.getOrder().getWarehouse());

        String trackingCode = returnRequest.getGhnReturnTrackingCode();
        if (!StringUtils.hasText(trackingCode)) {
            throw new ConflictException("Yêu cầu trả hàng chưa có mã thu hồi GHN.", "GHN_TRACKING_CODE_MISSING");
        }
        if (!SIMULATABLE_RETURN_STATUSES.contains(returnRequest.getStatus())) {
            throw new ConflictException("Hàng trả không còn trên đường về điểm ký gửi nên không giả lập GHN được.",
                    "RETURN_NOT_IN_TRANSIT");
        }

        String label = RETURN_PICKUP_LABELS.get(status);
        String target = "yêu cầu trả hàng " + returnRequestId;
        // GHN thật luôn báo picked trước delivered; bấm thẳng "Hàng đã về" thì bắn đủ hai bước
        // như đơn mua (webhook chỉ nhận delivered khi hàng trả đang SHIPPED_BACK)
        if ("delivered".equals(status) && returnRequest.getStatus() == ReturnRequestStatus.APPROVED) {
            fire(moderatorEmail, target, trackingCode, "picked", RETURN_PICKUP_LABELS.get("picked"));
        }
        fire(moderatorEmail, target, trackingCode, status, label);

        return returnResponse(returnRequest, status, label);
    }

    @Override
    @Transactional
    public SimulateGhnStatusResponse simulateReturnShipBack(String moderatorEmail, UUID returnRequestId, String ghnStatus) {
        String status = normalize(ghnStatus);
        if (!SHIP_BACK_LABELS.containsKey(status)) {
            throw new BadRequestException("Trạng thái giả lập không hợp lệ. Chỉ nhận: delivered, returned.");
        }

        Account moderator = loadModerator(moderatorEmail);
        ReturnRequest returnRequest = loadReturn(returnRequestId);
        requireSameWarehouse(moderator, returnRequest.getOrder().getWarehouse());

        String trackingCode = returnRequest.getShipBackTrackingCode();
        if (!StringUtils.hasText(trackingCode)) {
            throw new ConflictException("Chưa có vận đơn gửi lại hàng trả.", "GHN_TRACKING_CODE_MISSING");
        }
        if (returnRequest.getStatus() != ReturnRequestStatus.INVALID
                || returnRequest.getShipBackStatus() != ShipBackStatus.SHIPPING) {
            throw new ConflictException("Hàng trả không còn đang gửi lại qua GHN nên không giả lập được.",
                    "SHIP_BACK_NOT_IN_TRANSIT");
        }

        String label = SHIP_BACK_LABELS.get(status);
        fire(moderatorEmail, "gửi lại hàng trả " + returnRequestId, trackingCode, status, label);

        return returnResponse(returnRequest, status, label);
    }

    // ---------- dùng chung ----------

    private static String normalize(String ghnStatus) {
        return ghnStatus == null ? "" : ghnStatus.trim().toLowerCase(Locale.ROOT);
    }

    private Account loadModerator(String email) {
        return accountRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Account không tồn tại"));
    }

    private ReturnRequest loadReturn(UUID id) {
        return returnRequestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu trả hàng."));
    }

    private static void requireSameWarehouse(Account moderator, Warehouse warehouse) {
        if (moderator.getRole() != Role.MODERATOR
                || moderator.getWarehouse() == null
                || warehouse == null
                || !moderator.getWarehouse().getId().equals(warehouse.getId())) {
            throw new ForbiddenException("Chỉ Moderator của điểm ký gửi giữ đơn này mới được giả lập GHN.");
        }
    }

    private void fire(String moderatorEmail, String target, String trackingCode, String status, String description) {
        GhnWebhookPayload payload = new GhnWebhookPayload();
        payload.setOrderCode(trackingCode);
        payload.setStatus(status);
        payload.setDescription(description);
        payload.setTime(OffsetDateTime.now(ZoneOffset.ofHours(7)).toString());

        log.info("[GHN-SIMULATOR] {} giả lập '{}' cho {} (vận đơn {})", moderatorEmail, status, target, trackingCode);
        ghnWebhookService.handleWebhook(payload);
    }

    private static SimulateGhnStatusResponse returnResponse(ReturnRequest returnRequest, String status, String label) {
        return SimulateGhnStatusResponse.builder()
                .returnRequestId(returnRequest.getId().toString())
                .orderId(returnRequest.getOrder().getId().toString())
                .orderNo(returnRequest.getOrder().getOrderNo())
                .status(returnRequest.getStatus().name())
                .shipBackStatus(returnRequest.getShipBackStatus() != null
                        ? returnRequest.getShipBackStatus().name() : null)
                .ghnStatus(status)
                .ghnStatusLabel(label)
                .build();
    }
}
