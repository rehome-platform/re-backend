package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.component.BusinessNotifications;
import com.rehome.rehome.entity.enums.DegradedItemChoice;
import com.rehome.rehome.entity.enums.NotificationTargetType;
import com.rehome.rehome.entity.enums.NotificationType;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.marketplace.DegradedItemCase;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.repository.DegradedItemCaseRepository;
import com.rehome.rehome.repository.ProductRepository;
import com.rehome.rehome.service.DegradedCompensationService;
import com.rehome.rehome.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DegradedItemCaseLifecycleServiceImplTest {

    @Mock DegradedItemCaseRepository degradedItemCaseRepository;
    @Mock ProductRepository productRepository;
    @Mock NotificationService notificationService;
    @Mock BusinessNotifications businessNotifications;
    @Mock DegradedCompensationService degradedCompensationService;

    @InjectMocks
    DegradedItemCaseLifecycleServiceImpl service;

    static final long REMINDER_INTERVAL_DAYS = 7;
    static final String PRODUCT_ID = "Q7-AK-000845";
    static final BigDecimal COMPENSATION = new BigDecimal("270000.00");

    com.rehome.rehome.entity.auth.Account seller;
    Product product;

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(service, "reminderIntervalDays", REMINDER_INTERVAL_DAYS);

        seller = com.rehome.rehome.entity.auth.Account.builder().id(UUID.randomUUID()).build();
        product = Product.builder().id(PRODUCT_ID).name("Áo khoác Uniqlo")
                .status(ProductStatus.WAREHOUSE).member(seller).build();

        when(degradedItemCaseRepository.findDueForReminder(any(), any())).thenReturn(List.of());
        when(degradedItemCaseRepository.findAllByChoiceIsNullAndDecisionDeadlineBefore(any()))
                .thenReturn(List.of());
    }

    private DegradedItemCase caseFor(Instant decisionDeadline, Instant lastReminderSentAt) {
        return DegradedItemCase.builder().id(UUID.randomUUID()).product(product)
                .compensationAmount(COMPENSATION)
                .decisionDeadline(decisionDeadline).lastReminderSentAt(lastReminderSentAt).build();
    }

    /** Ca quá hạn được query trả về và khoá lại trả về chính nó. */
    private DegradedItemCase overdueCase() {
        DegradedItemCase degradedCase = caseFor(Instant.now().minus(1, ChronoUnit.HOURS), null);
        when(degradedItemCaseRepository.findAllByChoiceIsNullAndDecisionDeadlineBefore(any()))
                .thenReturn(List.of(degradedCase));
        when(degradedItemCaseRepository.findByIdForUpdate(degradedCase.getId()))
                .thenReturn(Optional.of(degradedCase));
        return degradedCase;
    }

    // ==================== nhắc nhở cách 7 ngày ====================

    @Test
    @DisplayName("ca đến hạn nhắc -> gửi thông báo DEGRADED_ITEM, deep-link DEGRADED_ITEM_CASE, cập nhật lastReminderSentAt")
    void sendReminders_dueCase_notifiesAndUpdatesLastReminder() {
        DegradedItemCase degradedCase = caseFor(Instant.now().plus(10, ChronoUnit.DAYS), null);
        when(degradedItemCaseRepository.findDueForReminder(any(), any())).thenReturn(List.of(degradedCase));

        Instant before = Instant.now();
        service.processRemindersAndDeadlines();
        Instant after = Instant.now();

        verify(notificationService).notify(
                eq(seller), eq(NotificationType.DEGRADED_ITEM), any(), any(),
                eq(NotificationTargetType.DEGRADED_ITEM_CASE), eq(degradedCase.getId()), isNull());

        assertThat(degradedCase.getLastReminderSentAt()).isBetween(before, after);
        verify(degradedItemCaseRepository).save(degradedCase);
    }

    @Test
    @DisplayName("không có ca nào đến hạn nhắc -> không gửi gì")
    void sendReminders_none_doesNothing() {
        service.processRemindersAndDeadlines();

        verify(notificationService, never()).notify(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("cutoff truyền cho query = now - reminderIntervalDays")
    void sendReminders_usesConfiguredCutoff() {
        Instant before = Instant.now();
        service.processRemindersAndDeadlines();
        Instant after = Instant.now();

        ArgumentCaptor<Instant> nowCaptor = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> cutoffCaptor = ArgumentCaptor.forClass(Instant.class);
        verify(degradedItemCaseRepository).findDueForReminder(nowCaptor.capture(), cutoffCaptor.capture());

        assertThat(nowCaptor.getValue()).isBetween(before, after);
        assertThat(cutoffCaptor.getValue())
                .isBetween(before.minus(REMINDER_INTERVAL_DAYS, ChronoUnit.DAYS).minusSeconds(2),
                        after.minus(REMINDER_INTERVAL_DAYS, ChronoUnit.DAYS).plusSeconds(2));
    }

    // ==================== quá hạn chọn phương án -> ReHome tự đền 100% ====================

    @Test
    @DisplayName("quá decisionDeadline mà choice vẫn null -> choice=UNCLAIMED, paidAmount=100%, product UNCLAIMED/DEGRADED_NO_DECISION")
    void markUnclaimed_overdueCase_setsChoiceAndProductStatus() {
        DegradedItemCase degradedCase = overdueCase();

        Instant before = Instant.now();
        service.processRemindersAndDeadlines();
        Instant after = Instant.now();

        assertThat(degradedCase.getChoice()).isEqualTo(DegradedItemChoice.UNCLAIMED);
        assertThat(degradedCase.getPaidAmount()).isEqualByComparingTo(COMPENSATION);
        assertThat(degradedCase.getDecidedAt()).isBetween(before, after);
        verify(degradedItemCaseRepository).save(degradedCase);

        assertThat(product.getStatus()).isEqualTo(ProductStatus.UNCLAIMED);
        assertThat(product.getUnclaimedReason())
                .isEqualTo(com.rehome.rehome.entity.enums.UnclaimedReason.DEGRADED_NO_DECISION);
        verify(productRepository).save(product);
    }

    @Test
    @DisplayName("quá hạn -> cộng ví 100% compensationAmount qua DegradedCompensationService (kèm đối ứng quỹ)")
    void markUnclaimed_overdueCase_paysFullCompensation() {
        DegradedItemCase degradedCase = overdueCase();

        service.processRemindersAndDeadlines();

        verify(degradedCompensationService).payout(degradedCase, COMPENSATION);
    }

    @Test
    @DisplayName("quá hạn -> báo người ký gửi đã đền 100%, deep-link DEGRADED_ITEM_CASE")
    void markUnclaimed_overdueCase_notifiesSeller() {
        DegradedItemCase degradedCase = overdueCase();

        service.processRemindersAndDeadlines();

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(businessNotifications).send(eq(seller), eq(NotificationType.WALLET_EVENT),
                eq("ReHome đã đền 100% cho món hàng xuống cấp"), body.capture(),
                eq(NotificationTargetType.DEGRADED_ITEM_CASE), eq(degradedCase.getId()));
        assertThat(body.getValue())
                .startsWith("Bạn chưa chọn cách đền cho \"Áo khoác Uniqlo\" trước ")
                .contains("ReHome đã đền 100% (270.000 đ) vào ví, món hàng thuộc về ReHome.");
    }

    @Test
    @DisplayName("khoá lại thấy Member vừa chốt (choice != null) -> bỏ qua, không trả tiền")
    void markUnclaimed_decidedMeanwhile_skips() {
        DegradedItemCase degradedCase = overdueCase();
        DegradedItemCase locked = DegradedItemCase.builder().id(degradedCase.getId()).product(product)
                .compensationAmount(COMPENSATION).choice(DegradedItemChoice.FULL_COMPENSATION)
                .paidAmount(COMPENSATION).build();
        when(degradedItemCaseRepository.findByIdForUpdate(degradedCase.getId())).thenReturn(Optional.of(locked));

        service.processRemindersAndDeadlines();

        assertThat(locked.getChoice()).isEqualTo(DegradedItemChoice.FULL_COMPENSATION);
        verify(degradedCompensationService, never()).payout(any(), any());
        verify(productRepository, never()).save(any());
        verify(businessNotifications, never()).send(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("ca đã có paidAmount > 0 -> không trả lần 2")
    void markUnclaimed_alreadyPaid_skips() {
        DegradedItemCase degradedCase = overdueCase();
        degradedCase.setPaidAmount(COMPENSATION);

        service.processRemindersAndDeadlines();

        assertThat(degradedCase.getChoice()).isNull();
        verify(degradedCompensationService, never()).payout(any(), any());
        verify(productRepository, never()).save(any());
    }

    @Test
    @DisplayName("chạy job lần 2 (query đã lọc choice null nên không còn ca) -> không cộng thêm")
    void markUnclaimed_secondRun_doesNotPayAgain() {
        DegradedItemCase degradedCase = overdueCase();
        service.processRemindersAndDeadlines();

        when(degradedItemCaseRepository.findAllByChoiceIsNullAndDecisionDeadlineBefore(any()))
                .thenReturn(List.of());
        service.processRemindersAndDeadlines();

        verify(degradedCompensationService, times(1)).payout(degradedCase, COMPENSATION);
    }

    @Test
    @DisplayName("không ca nào quá hạn -> không đổi gì")
    void markUnclaimed_none_doesNothing() {
        service.processRemindersAndDeadlines();

        verify(productRepository, never()).save(any());
        verify(degradedCompensationService, never()).payout(any(), any());
    }

    // ==================== B49 mục 5: chọn nhận lại món mà không đến lấy ====================

    private DegradedItemCase partialCase(Instant pickupDeadline) {
        product.setStatus(ProductStatus.WITHDRAWN);
        return DegradedItemCase.builder().id(UUID.randomUUID()).product(product)
                .choice(DegradedItemChoice.PARTIAL_WITH_ITEM_BACK)
                .compensationAmount(COMPENSATION).paidAmount(new BigDecimal("135000.00"))
                .decidedAt(Instant.now().minus(8, ChronoUnit.DAYS))
                .pickupDeadline(pickupDeadline).build();
    }

    @Test
    @DisplayName("sắp tới pickupDeadline -> nhắc 1 lần (DEGRADED_ITEM), ghi pickupReminderSentAt")
    void pickupReminder_sentOnceAndStamped() {
        DegradedItemCase degradedCase = partialCase(Instant.now().plus(12, ChronoUnit.HOURS));
        when(degradedItemCaseRepository.findPickupDueForReminder(any(), any())).thenReturn(List.of(degradedCase));

        service.processRemindersAndDeadlines();

        verify(businessNotifications).send(eq(seller), eq(NotificationType.DEGRADED_ITEM),
                eq("Sắp hết hạn nhận lại món xuống cấp"), any(),
                eq(NotificationTargetType.DEGRADED_ITEM_CASE), eq(degradedCase.getId()));
        assertThat(degradedCase.getPickupReminderSentAt()).isNotNull();
        verify(degradedItemCaseRepository).save(degradedCase);
    }

    @Test
    @DisplayName("cửa sổ nhắc lấy món = (now, now + 1 ngày]")
    void pickupReminder_windowIsOneDay() {
        service.processRemindersAndDeadlines();

        ArgumentCaptor<Instant> now = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> until = ArgumentCaptor.forClass(Instant.class);
        verify(degradedItemCaseRepository).findPickupDueForReminder(now.capture(), until.capture());
        assertThat(java.time.Duration.between(now.getValue(), until.getValue())).isEqualTo(java.time.Duration.ofDays(1));
    }

    @Test
    @DisplayName("quá pickupDeadline chưa lấy -> product UNCLAIMED/DEGRADED_NOT_PICKED_UP, giữ tiền đã đền, thông báo")
    void missedPickup_marksUnclaimed_keepsPartialPayment() {
        DegradedItemCase degradedCase = partialCase(Instant.now().minus(1, ChronoUnit.HOURS));
        when(degradedItemCaseRepository.findPickupOverdue(any())).thenReturn(List.of(degradedCase));
        when(degradedItemCaseRepository.findByIdForUpdate(degradedCase.getId())).thenReturn(Optional.of(degradedCase));
        when(productRepository.findByIdForUpdate(PRODUCT_ID)).thenReturn(Optional.of(product));

        service.processRemindersAndDeadlines();

        assertThat(product.getStatus()).isEqualTo(ProductStatus.UNCLAIMED);
        assertThat(product.getUnclaimedReason())
                .isEqualTo(com.rehome.rehome.entity.enums.UnclaimedReason.DEGRADED_NOT_PICKED_UP);
        assertThat(degradedCase.getPickupExpiredAt()).isNotNull();
        assertThat(degradedCase.getPaidAmount()).isEqualByComparingTo("135000");
        assertThat(degradedCase.getChoice()).isEqualTo(DegradedItemChoice.PARTIAL_WITH_ITEM_BACK);
        verify(degradedCompensationService, never()).payout(any(), any());
        verify(businessNotifications).send(eq(seller), eq(NotificationType.DEGRADED_ITEM),
                eq("Quá hạn nhận lại món xuống cấp"), any(),
                eq(NotificationTargetType.DEGRADED_ITEM_CASE), eq(degradedCase.getId()));
    }

    @Test
    @DisplayName("khoá lại thấy món vừa được lấy -> bỏ qua, không chuyển vô thừa nhận")
    void missedPickup_pickedUpMeanwhile_skips() {
        DegradedItemCase degradedCase = partialCase(Instant.now().minus(1, ChronoUnit.HOURS));
        DegradedItemCase locked = partialCase(degradedCase.getPickupDeadline());
        locked.setPickedUpAt(Instant.now());
        when(degradedItemCaseRepository.findPickupOverdue(any())).thenReturn(List.of(degradedCase));
        when(degradedItemCaseRepository.findByIdForUpdate(degradedCase.getId())).thenReturn(Optional.of(locked));

        service.processRemindersAndDeadlines();

        assertThat(product.getStatus()).isEqualTo(ProductStatus.WITHDRAWN);
        assertThat(locked.getPickupExpiredAt()).isNull();
        verify(productRepository, never()).save(any());
    }
}
