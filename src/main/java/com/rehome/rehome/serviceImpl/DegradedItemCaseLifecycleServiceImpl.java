package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.util.NotificationFormatting;

import com.rehome.rehome.component.BusinessNotifications;
import com.rehome.rehome.entity.enums.DegradedItemChoice;
import com.rehome.rehome.entity.enums.NotificationTargetType;
import com.rehome.rehome.entity.enums.NotificationType;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.enums.UnclaimedReason;
import com.rehome.rehome.entity.marketplace.DegradedItemCase;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.repository.DegradedItemCaseRepository;
import com.rehome.rehome.repository.ProductRepository;
import com.rehome.rehome.service.DegradedCompensationService;
import com.rehome.rehome.service.DegradedItemCaseLifecycleService;
import com.rehome.rehome.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class DegradedItemCaseLifecycleServiceImpl implements DegradedItemCaseLifecycleService {

    private final DegradedItemCaseRepository degradedItemCaseRepository;
    private final ProductRepository productRepository;
    private final NotificationService notificationService;
    private final BusinessNotifications businessNotifications;
    private final DegradedCompensationService degradedCompensationService;

    private static final java.time.Duration PICKUP_REMINDER_LEAD = java.time.Duration.ofDays(1);

    @Value("${app.degraded-item.reminder-interval-days}")
    private long reminderIntervalDays;

    @Override
    @Scheduled(fixedRateString = "${app.degraded-item.auto-process-check-interval-ms}")
    @Transactional
    public void processRemindersAndDeadlines() {
        Instant now = Instant.now();
        sendReminders(now);
        markUnclaimedForOverdueDecisions(now);
        remindPickupDeadline(now);
        markUnclaimedForMissedPickup(now);
    }

    /** Nhắc một lần, trước pickupDeadline PICKUP_REMINDER_LEAD, cho ca đã chọn nhận lại món. */
    private void remindPickupDeadline(Instant now) {
        for (DegradedItemCase degradedCase : degradedItemCaseRepository
                .findPickupDueForReminder(now, now.plus(PICKUP_REMINDER_LEAD))) {
            Product product = degradedCase.getProduct();
            businessNotifications.send(product.getMember(), NotificationType.DEGRADED_ITEM,
                    "Sắp hết hạn nhận lại món xuống cấp",
                    "Vui lòng đến điểm ký gửi nhận lại \"" + product.getName() + "\" trước "
                            + NotificationFormatting.deadline(degradedCase.getPickupDeadline())
                            + ". Quá hạn, món hàng sẽ thuộc về ReHome.",
                    NotificationTargetType.DEGRADED_ITEM_CASE, degradedCase.getId());

            degradedCase.setPickupReminderSentAt(now);
            degradedItemCaseRepository.save(degradedCase);
            log.info(">>>> Da nhac Member den lay mon xuong cap: degradedItemCaseId={}", degradedCase.getId());
        }
    }

    /**
     * Chọn đền một phần + nhận lại món mà quá pickupDeadline không đến lấy: món thành UNCLAIMED
     * (DEGRADED_NOT_PICKED_UP). Tiền đền một phần đã trả giữ nguyên, không thu hồi.
     */
    private void markUnclaimedForMissedPickup(Instant now) {
        for (DegradedItemCase overdue : degradedItemCaseRepository.findPickupOverdue(now)) {
            DegradedItemCase degradedCase = degradedItemCaseRepository.findByIdForUpdate(overdue.getId())
                    .orElse(null);
            if (degradedCase == null || degradedCase.getChoice() != DegradedItemChoice.PARTIAL_WITH_ITEM_BACK
                    || degradedCase.getPickedUpAt() != null || degradedCase.isItemDonated()
                    || degradedCase.getPickupExpiredAt() != null) {
                continue;
            }
            degradedCase.setPickupExpiredAt(now);
            degradedItemCaseRepository.save(degradedCase);

            Product product = productRepository.findByIdForUpdate(degradedCase.getProduct().getId())
                    .orElse(null);
            if (product == null || product.getStatus() != ProductStatus.WITHDRAWN) {
                log.warn(">>>> Ca xuong cap qua han lay mon nhung mon khong con WITHDRAWN, bo qua chuyen trang thai: "
                        + "degradedItemCaseId={}, status={}", degradedCase.getId(),
                        product == null ? null : product.getStatus());
                continue;
            }
            product.setStatus(ProductStatus.UNCLAIMED);
            product.setUnclaimedReason(UnclaimedReason.DEGRADED_NOT_PICKED_UP);
            productRepository.save(product);

            businessNotifications.send(product.getMember(), NotificationType.DEGRADED_ITEM,
                    "Quá hạn nhận lại món xuống cấp",
                    "Bạn chưa đến nhận lại \"" + product.getName() + "\" trước "
                            + NotificationFormatting.deadline(degradedCase.getPickupDeadline())
                            + ". Món hàng đã thuộc về ReHome; khoản đền "
                            + NotificationFormatting.vnd(degradedCase.getPaidAmount())
                            + " đã nhận vẫn được giữ nguyên.",
                    NotificationTargetType.DEGRADED_ITEM_CASE, degradedCase.getId());

            log.info(">>>> Qua han lay mon xuong cap, danh dau vo thua nhan: degradedItemCaseId={}, productId={}",
                    degradedCase.getId(), product.getId());
        }
    }

    private void sendReminders(Instant now) {
        Instant reminderCutoff = now.minus(reminderIntervalDays, ChronoUnit.DAYS);

        for (DegradedItemCase degradedCase : degradedItemCaseRepository.findDueForReminder(now, reminderCutoff)) {
            Product product = degradedCase.getProduct();

            notificationService.notify(
                    product.getMember(),
                    NotificationType.DEGRADED_ITEM,
                    "Nhắc chốt phương án đền bù hàng xuống cấp",
                    "Sản phẩm \"" + product.getName() + "\" đang chờ bạn chọn phương án đền bù, "
                            + "hạn đến " + NotificationFormatting.deadline(degradedCase.getDecisionDeadline()) + ".",
                    NotificationTargetType.DEGRADED_ITEM_CASE,
                    degradedCase.getId(),
                    null);

            degradedCase.setLastReminderSentAt(now);
            degradedItemCaseRepository.save(degradedCase);

            log.info(">>>> Da nhac Member chot phuong an den bu: degradedItemCaseId={}", degradedCase.getId());
        }
    }

    /**
     * Quá decisionDeadline mà Member chưa chọn: ReHome tự đền 100% compensationAmount vào ví,
     * món hàng thuộc ReHome (UNCLAIMED / DEGRADED_NO_DECISION). Mỗi ca được khoá lại và kiểm tra
     * lần nữa (choice null, chưa trả đồng nào) để không trả 2 lần khi Member chốt sát hạn
     * hoặc khi có hơn một instance cùng chạy job.
     */
    private void markUnclaimedForOverdueDecisions(Instant now) {
        for (DegradedItemCase overdue : degradedItemCaseRepository
                .findAllByChoiceIsNullAndDecisionDeadlineBefore(now)) {
            DegradedItemCase degradedCase = degradedItemCaseRepository.findByIdForUpdate(overdue.getId())
                    .orElse(null);
            if (degradedCase == null || degradedCase.getChoice() != null || alreadyPaid(degradedCase)) {
                continue;
            }

            BigDecimal paidAmount = degradedCase.getCompensationAmount();
            degradedCase.setChoice(DegradedItemChoice.UNCLAIMED);
            degradedCase.setPaidAmount(paidAmount);
            degradedCase.setDecidedAt(now);
            degradedItemCaseRepository.save(degradedCase);

            Product product = degradedCase.getProduct();
            product.setStatus(ProductStatus.UNCLAIMED);
            product.setUnclaimedReason(UnclaimedReason.DEGRADED_NO_DECISION);
            productRepository.save(product);

            if (paidAmount != null && paidAmount.signum() > 0) {
                degradedCompensationService.payout(degradedCase, paidAmount);
            }

            businessNotifications.send(
                    product.getMember(),
                    NotificationType.WALLET_EVENT,
                    "ReHome đã đền 100% cho món hàng xuống cấp",
                    "Bạn chưa chọn cách đền cho \"" + product.getName() + "\" trước "
                            + NotificationFormatting.deadline(degradedCase.getDecisionDeadline())
                            + ". ReHome đã đền 100% (" + NotificationFormatting.vnd(paidAmount)
                            + ") vào ví, món hàng thuộc về ReHome.",
                    NotificationTargetType.DEGRADED_ITEM_CASE,
                    degradedCase.getId());

            log.info(">>>> Qua han chon phuong an den bu, tu den 100% va danh dau vo thua nhan: "
                            + "degradedItemCaseId={}, productId={}, paidAmount={}",
                    degradedCase.getId(), product.getId(), paidAmount);
        }
    }

    private static boolean alreadyPaid(DegradedItemCase degradedCase) {
        return degradedCase.getPaidAmount() != null && degradedCase.getPaidAmount().signum() != 0;
    }
}
