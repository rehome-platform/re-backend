package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.component.AuditLogger;
import com.rehome.rehome.component.BusinessNotifications;
import com.rehome.rehome.entity.enums.NotificationTargetType;
import com.rehome.rehome.entity.enums.NotificationType;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.enums.QueueType;
import com.rehome.rehome.entity.enums.ReturnRequestStatus;
import com.rehome.rehome.entity.enums.ShipBackStatus;
import com.rehome.rehome.entity.enums.UnclaimedReason;
import com.rehome.rehome.entity.enums.WarehouseAuditGroup;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.ReturnRequest;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.repository.OrderItemRepository;
import com.rehome.rehome.repository.ProductRepository;
import com.rehome.rehome.repository.ReturnRequestRepository;
import com.rehome.rehome.service.QueueService;
import com.rehome.rehome.service.ReturnRequestAutoExpireService;
import com.rehome.rehome.util.NotificationFormatting;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReturnRequestAutoExpireServiceImpl implements ReturnRequestAutoExpireService {

    private static final Set<ShipBackStatus> ACTIVE_OR_DONE_SHIP_BACK = EnumSet.of(
            ShipBackStatus.PAID, ShipBackStatus.SHIPPING, ShipBackStatus.DELIVERED);

    static final String UNCOLLECTED_NOTE = "Quá hạn nhận lại tại điểm ký gửi, món chuyển sang vô thừa nhận.";
    static final Duration PICKUP_REMINDER_LEAD = Duration.ofDays(1);

    private final ReturnRequestRepository returnRequestRepository;
    private final OrderItemRepository orderItemRepository;
    private final ProductRepository productRepository;
    private final QueueService queueService;
    private final BusinessNotifications businessNotifications;
    private final AuditLogger auditLogger;

    @Override
    @Scheduled(fixedRateString = "${app.return.auto-expire-check-interval-ms}")
    @Transactional
    public void cancelNotHandedOverRequests() {

        List<ReturnRequest> expired = returnRequestRepository.findAllByStatusAndHandoverDeadlineBefore(
                ReturnRequestStatus.APPROVED, Instant.now());

        for (ReturnRequest returnRequest : expired) {
            returnRequest.setStatus(ReturnRequestStatus.CANCELLED);
            returnRequest.setResolutionNote("Quá hạn bàn giao hàng trả cho GHN, yêu cầu bị hủy tự động.");
            returnRequest.setResolvedAt(Instant.now());
            returnRequestRepository.save(returnRequest);
            queueService.dequeue(QueueType.RETURN, returnRequest.getId().toString());

            log.info(">>>> Tu huy yeu cau tra hang qua han ban giao: returnRequestId={}", returnRequest.getId());
        }
    }

    @Override
    @Scheduled(fixedRateString = "${app.return.auto-expire-check-interval-ms}")
    @Transactional
    public void expireUncollectedInvalidReturns() {

        Instant now = Instant.now();
        for (UUID id : returnRequestRepository.findUncollectedInvalidIdsPastPickupDeadline(now)) {
            // Khoá rồi kiểm tra lại: quầy có thể vừa giao hàng, hoặc người mua vừa trả phí gửi lại
            ReturnRequest returnRequest = returnRequestRepository.findByIdForUpdate(id).orElse(null);
            if (returnRequest == null
                    || returnRequest.getStatus() != ReturnRequestStatus.INVALID
                    || returnRequest.getResolvedAt() != null
                    || returnRequest.getPickedUpAt() != null
                    || returnRequest.getPickupDeadline() == null
                    || !now.isAfter(returnRequest.getPickupDeadline())) {
                continue;
            }
            if (returnRequest.getShipBackStatus() != null
                    && ACTIVE_OR_DONE_SHIP_BACK.contains(returnRequest.getShipBackStatus())) {
                continue;
            }
            if (returnRequest.getShipBackStatus() == ShipBackStatus.AWAITING_PAYMENT) {
                returnRequest.setInvalidReturnChoice(null);
                ReturnRequestServiceImpl.clearUnpaidShipBackFields(returnRequest);
            }

            Order order = returnRequest.getOrder();
            List<String> productNames = new ArrayList<>();
            // Không join fetch product: findByIdForUpdate phải đọc lại trạng thái sau khi khoá,
            // một Product đã nằm sẵn trong session sẽ bị trả lại nguyên như cũ
            List<OrderItem> items = new ArrayList<>(orderItemRepository.findAllByOrder_Id(order.getId()));
            items.sort(java.util.Comparator.comparing(OrderItem::getId));
            for (OrderItem item : items) {
                Product product = productRepository.findByIdForUpdate(item.getProduct().getId()).orElse(null);
                if (product == null) {
                    continue;
                }
                productNames.add(product.getName());
                if (product.getStatus() != ProductStatus.SOLD) {
                    log.warn(">>>> Hang tra khong hop le qua han nhung mon khong o trang thai SOLD, giu nguyen: "
                            + "returnRequestId={}, productId={}, status={}", id, product.getId(), product.getStatus());
                    continue;
                }
                product.setStatus(ProductStatus.UNCLAIMED);
                product.setUnclaimedReason(UnclaimedReason.INVALID_RETURN_NOT_COLLECTED);
                product.setUnclaimedReturnRequestId(returnRequest.getId());
                productRepository.save(product);
            }

            returnRequest.setResolutionNote(UNCOLLECTED_NOTE);
            returnRequest.setResolvedAt(now);
            returnRequestRepository.save(returnRequest);

            Warehouse warehouse = order.getWarehouse();
            if (warehouse != null) {
                auditLogger.logWarehouseOp(null, warehouse, WarehouseAuditGroup.INVENTORY,
                        "MARK_UNCLAIMED_INVALID_RETURN", "RETURN_REQUEST", returnRequest.getId().toString(),
                        "UNCLAIMED", order.getOrderNo());
            } else {
                auditLogger.logSystemOperation("MARK_UNCLAIMED_INVALID_RETURN", "RETURN_REQUEST",
                        returnRequest.getId(), "UNCLAIMED", "RETURN_AUTO_EXPIRE");
            }

            businessNotifications.send(order.getBuyer(), NotificationType.ORDER_UPDATE,
                    "Hàng trả đã quá hạn nhận lại",
                    "Bạn không nhận lại món " + joinNames(productNames) + " (đơn " + order.getOrderNo()
                            + ") trước hạn " + NotificationFormatting.deadline(returnRequest.getPickupDeadline())
                            + ". Món đã được chuyển sang diện vô thừa nhận và sẽ được trao cho tổ chức từ thiện đối tác.",
                    NotificationTargetType.RETURN_REQUEST, returnRequest.getId());

            log.info(">>>> Het han nhan lai hang tra khong hop le, chuyen vo thua nhan: returnRequestId={}", id);
        }
    }

    @Override
    @Scheduled(fixedRateString = "${app.return.auto-expire-check-interval-ms}")
    @Transactional
    public void remindInvalidReturnPickupDeadline() {

        Instant now = Instant.now();
        List<ReturnRequest> dueSoon = returnRequestRepository
                .findAllByStatusAndPickupDeadlineBetweenAndResolvedAtIsNullAndPickedUpAtIsNull(
                        ReturnRequestStatus.INVALID, now, now.plus(PICKUP_REMINDER_LEAD));

        for (ReturnRequest returnRequest : dueSoon) {
            if (returnRequest.getShipBackStatus() != null
                    && ACTIVE_OR_DONE_SHIP_BACK.contains(returnRequest.getShipBackStatus())) {
                continue;
            }
            // Đã nhắc cho đúng hạn này rồi. Gửi lại thất bại sẽ đặt hạn mới, khi đó nhắc lại lần nữa.
            Instant sentAt = returnRequest.getPickupReminderSentAt();
            if (sentAt != null && !sentAt.isBefore(returnRequest.getPickupDeadline().minus(PICKUP_REMINDER_LEAD))) {
                continue;
            }

            Order order = returnRequest.getOrder();
            String names = joinNames(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(order.getId())
                    .stream().map(item -> item.getProduct().getName()).toList());
            // Gửi lại thất bại một lần thì không được chọn gửi lại nữa (RETURN_SHIP_BACK_NOT_ALLOWED)
            String message = returnRequest.getShipBackStatus() == ShipBackStatus.FAILED
                    ? "Còn 1 ngày để nhận lại món " + names + " tại điểm ký gửi."
                    : "Còn 1 ngày để nhận lại món " + names + " tại điểm ký gửi hoặc trả phí gửi lại.";

            businessNotifications.send(order.getBuyer(), NotificationType.ORDER_UPDATE,
                    "Sắp hết hạn nhận lại hàng trả", message,
                    NotificationTargetType.RETURN_REQUEST, returnRequest.getId());

            returnRequest.setPickupReminderSentAt(now);
            returnRequestRepository.save(returnRequest);

            log.info(">>>> Da nhac nguoi mua nhan lai hang tra khong hop le: returnRequestId={}", returnRequest.getId());
        }
    }

    private static String joinNames(List<String> names) {
        return String.join(", ", names);
    }

    @Override
    @Scheduled(fixedRateString = "${app.return.auto-expire-check-interval-ms}")
    @Transactional
    public void expireOverdueShipBackPayments() {

        Instant now = Instant.now();
        List<ReturnRequest> overdue = returnRequestRepository
                .findAllByShipBackStatusAndShipBackFeeDeadlineBefore(ShipBackStatus.AWAITING_PAYMENT, now);

        for (ReturnRequest returnRequest : overdue) {
            returnRequest.setInvalidReturnChoice(null);
            ReturnRequestServiceImpl.clearUnpaidShipBackFields(returnRequest);
            returnRequestRepository.save(returnRequest);

            if (returnRequest.getResolvedAt() == null
                    && (returnRequest.getPickupDeadline() == null || !now.isAfter(returnRequest.getPickupDeadline()))
                    && returnRequest.getOrder() != null) {
                String message = returnRequest.getPickupDeadline() != null
                        ? "Quá hạn trả phí gửi lại, vui lòng chọn lại cách nhận hàng trước "
                                + NotificationFormatting.deadline(returnRequest.getPickupDeadline()) + "."
                        : "Quá hạn trả phí gửi lại, vui lòng chọn lại cách nhận hàng.";
                businessNotifications.returned(returnRequest, NotificationType.ORDER_UPDATE,
                        "Quá hạn trả phí gửi lại hàng", message);
            }

            log.info(">>>> Qua han tra phi gui lai hang tra, xoa lua chon: returnRequestId={}", returnRequest.getId());
        }
    }
}
