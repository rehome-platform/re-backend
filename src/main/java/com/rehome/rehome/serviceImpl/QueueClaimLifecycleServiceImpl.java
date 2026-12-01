package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.component.BusinessNotifications;
import com.rehome.rehome.constant.SystemConfigKeys;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.NotificationType;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.marketplace.QueueItem;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.QueueItemRepository;
import com.rehome.rehome.service.SystemConfigReader;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class QueueClaimLifecycleServiceImpl {

    private final QueueItemRepository queueItemRepository;
    private final AccountRepository accountRepository;
    private final SystemConfigReader systemConfigReader;
    private final BusinessNotifications businessNotifications;

    @Scheduled(fixedDelayString = "${app.queue.auto-release-check-interval-ms:60000}")
    @Transactional
    public void releaseOverdueClaims() {
        int overdueHours = systemConfigReader.getInt(SystemConfigKeys.OVERDUE_TASK_HOURS,
                SystemConfigKeys.DEFAULT_OVERDUE_TASK_HOURS);
        Instant now = Instant.now();
        Instant cutoff = now.minus(overdueHours, ChronoUnit.HOURS);

        for (QueueItem item : queueItemRepository.findByClaimedAtBeforeAndClaimedByIsNotNull(cutoff)) {
            Account previousOwner = item.getClaimedBy();
            Instant claimedAt = item.getClaimedAt();
            if (previousOwner == null || claimedAt == null) {
                continue;
            }

            int released = queueItemRepository.releaseIfUnchanged(item.getId(), previousOwner, claimedAt);
            if (released == 0) {
                continue;
            }

            String body = "Công việc " + item.getType() + " (" + item.getRefId()
                    + ") đã được tự nhả sau " + overdueHours + " giờ chưa xử lý.";
            accountRepository.findByRole(Role.ADMIN).forEach(admin ->
                    businessNotifications.withoutTarget(admin, NotificationType.QUEUE_TASK,
                            "Công việc quá hạn đã được nhả", body));
            log.info("Released overdue queue claim: type={}, refId={}, previousOwner={}",
                    item.getType(), item.getRefId(), previousOwner.getId());
        }
    }
}
