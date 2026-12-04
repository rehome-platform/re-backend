package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.dto.request.GhnWebhookPayload;
import com.rehome.rehome.dto.response.SimulateGhnStatusResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.OrderStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.exception.BadRequestException;
import com.rehome.rehome.exception.ConflictException;
import com.rehome.rehome.exception.ForbiddenException;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.OrderRepository;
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
import java.util.Set;
import java.util.UUID;

/**
 * Dựng đúng payload GHN sẽ gửi rồi đưa vào {@link GhnWebhookService#handleWebhook} — không có
 * logic chuyển trạng thái riêng, nên kết quả demo giống hệt khi GHN gọi webhook thật.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.demo.ghn-simulator-enabled", havingValue = "true")
public class GhnSimulatorServiceImpl implements GhnSimulatorService {

    /** Chỉ các bước của chiều giao thành công; huỷ / thất lạc không mở cho nút demo. */
    static final Set<String> ALLOWED_STATUSES = Set.of("picked", "delivering", "delivered");

    private static final Set<OrderStatus> SIMULATABLE_ORDER_STATUSES = Set.of(OrderStatus.PACKED, OrderStatus.SHIPPING);

    private final AccountRepository accountRepository;
    private final OrderRepository orderRepository;
    private final GhnWebhookService ghnWebhookService;

    @Override
    @Transactional
    public SimulateGhnStatusResponse simulate(String moderatorEmail, UUID orderId, String ghnStatus) {
        String status = ghnStatus == null ? "" : ghnStatus.trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_STATUSES.contains(status)) {
            throw new BadRequestException("Trạng thái giả lập không hợp lệ. Chỉ nhận: picked, delivering, delivered.");
        }

        Account moderator = accountRepository.findByEmail(moderatorEmail)
                .orElseThrow(() -> new IllegalArgumentException("Account không tồn tại"));
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng."));

        if (moderator.getRole() != Role.MODERATOR
                || moderator.getWarehouse() == null
                || order.getWarehouse() == null
                || !moderator.getWarehouse().getId().equals(order.getWarehouse().getId())) {
            throw new ForbiddenException("Chỉ Moderator của điểm ký gửi giữ đơn này mới được giả lập GHN.");
        }
        if (!StringUtils.hasText(order.getGhnTrackingCode())) {
            throw new ConflictException("Đơn chưa có mã vận đơn GHN.", "GHN_TRACKING_CODE_MISSING");
        }
        if (!SIMULATABLE_ORDER_STATUSES.contains(order.getStatus())) {
            throw new ConflictException("Đơn không còn ở bước vận chuyển nên không giả lập GHN được.",
                    "ORDER_NOT_IN_TRANSIT");
        }

        GhnWebhookPayload payload = new GhnWebhookPayload();
        payload.setOrderCode(order.getGhnTrackingCode());
        payload.setStatus(status);
        payload.setDescription(GhnStatusLabels.of(status));
        payload.setTime(OffsetDateTime.now(ZoneOffset.ofHours(7)).toString());

        log.info("[GHN-SIMULATOR] {} giả lập '{}' cho đơn {} (vận đơn {})",
                moderatorEmail, status, order.getOrderNo(), order.getGhnTrackingCode());
        ghnWebhookService.handleWebhook(payload);

        return SimulateGhnStatusResponse.builder()
                .orderId(order.getId().toString())
                .orderNo(order.getOrderNo())
                .status(order.getStatus().name())
                .ghnStatus(status)
                .ghnStatusLabel(payload.getDescription())
                .handedOverAt(order.getHandedOverAt())
                .deliveredAt(order.getDeliveredAt())
                .autoCompleteDeadline(order.getAutoCompleteDeadline())
                .returnDeadline(order.getReturnDeadline())
                .build();
    }
}
