package com.rehome.rehome.serviceImpl;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rehome.rehome.component.BusinessNotifications;
import com.rehome.rehome.constant.SystemConfigKeys;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.NotificationType;
import com.rehome.rehome.entity.enums.QueueType;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.marketplace.QueueItem;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.QueueItemRepository;
import com.rehome.rehome.service.SystemConfigReader;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class QueueClaimLifecycleServiceImplTest {

    @Mock private QueueItemRepository queueItemRepository;
    @Mock private AccountRepository accountRepository;
    @Mock private SystemConfigReader systemConfigReader;
    @Mock private BusinessNotifications businessNotifications;
    @InjectMocks private QueueClaimLifecycleServiceImpl service;

    @Test
    void overdueClaimIsReleasedAndAdminsAreNotified() {
        int overdueHours = 24;
        Instant claimedAt = Instant.parse("2026-01-01T00:00:00Z");
        Account owner = mock(Account.class);
        Account admin = mock(Account.class);
        QueueItem item = mock(QueueItem.class);
        when(systemConfigReader.getInt(SystemConfigKeys.OVERDUE_TASK_HOURS,
                SystemConfigKeys.DEFAULT_OVERDUE_TASK_HOURS)).thenReturn(overdueHours);
        when(queueItemRepository.findByClaimedAtBeforeAndClaimedByIsNotNull(any())).thenReturn(List.of(item));
        when(item.getClaimedBy()).thenReturn(owner);
        when(item.getClaimedAt()).thenReturn(claimedAt);
        when(item.getId()).thenReturn("queue-id");
        when(item.getType()).thenReturn(QueueType.FORM_REVIEW);
        when(item.getRefId()).thenReturn("form-id");
        when(owner.getId()).thenReturn(java.util.UUID.randomUUID());
        when(queueItemRepository.releaseIfUnchanged("queue-id", owner, claimedAt)).thenReturn(1);
        when(accountRepository.findByRole(Role.ADMIN)).thenReturn(List.of(admin));

        service.releaseOverdueClaims();

        verify(queueItemRepository).releaseIfUnchanged("queue-id", owner, claimedAt);
        verify(businessNotifications).withoutTarget(eq(admin), eq(NotificationType.QUEUE_TASK),
                eq("Công việc quá hạn đã được nhả"), any());
    }

    @Test
    void refreshedClaimIsNotReleasedOrReported() {
        Instant claimedAt = Instant.parse("2026-01-01T00:00:00Z");
        Account owner = mock(Account.class);
        QueueItem item = mock(QueueItem.class);
        when(systemConfigReader.getInt(SystemConfigKeys.OVERDUE_TASK_HOURS,
                SystemConfigKeys.DEFAULT_OVERDUE_TASK_HOURS)).thenReturn(24);
        when(queueItemRepository.findByClaimedAtBeforeAndClaimedByIsNotNull(any())).thenReturn(List.of(item));
        when(item.getClaimedBy()).thenReturn(owner);
        when(item.getClaimedAt()).thenReturn(claimedAt);
        when(item.getId()).thenReturn("queue-id");
        when(queueItemRepository.releaseIfUnchanged("queue-id", owner, claimedAt)).thenReturn(0);

        service.releaseOverdueClaims();

        verify(accountRepository, never()).findByRole(Role.ADMIN);
        verify(businessNotifications, never()).withoutTarget(any(), any(), any(), any());
    }
}
