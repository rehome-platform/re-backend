package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.component.BusinessNotifications;
import com.rehome.rehome.entity.enums.EndOfTermChoice;
import com.rehome.rehome.entity.enums.NotificationType;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.marketplace.ConsignmentReceipt;
import com.rehome.rehome.entity.marketplace.EndOfTermDecision;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.ConsignmentReceiptRepository;
import com.rehome.rehome.repository.EndOfTermDecisionRepository;
import com.rehome.rehome.repository.ProductRepository;
import com.rehome.rehome.repository.ReConsignNegotiationHistoryRepository;
import com.rehome.rehome.service.EndOfTermDecisionService;
import com.rehome.rehome.service.SystemConfigReader;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EndOfTermLifecycleServiceImplTest {

    @Mock ProductRepository productRepository;
    @Mock EndOfTermDecisionRepository endOfTermDecisionRepository;
    @Mock EndOfTermDecisionService endOfTermDecisionService;
    @Mock ConsignmentReceiptRepository consignmentReceiptRepository;
    @Mock AccountRepository accountRepository;
    @Mock BusinessNotifications businessNotifications;
    @Mock SystemConfigReader systemConfigReader;
    @Mock ReConsignNegotiationHistoryRepository negotiationHistoryRepository;

    @InjectMocks
    EndOfTermLifecycleServiceImpl service;

    static final long TAKE_BACK_PICKUP_DEADLINE_DAYS = 30;
    static final String PRODUCT_ID = "Q7-AK-000845";

    ConsignmentReceipt receipt;

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(service, "takeBackPickupDeadlineDays", TAKE_BACK_PICKUP_DEADLINE_DAYS);

        receipt = ConsignmentReceipt.builder().termLengthDays(30).maxRenewals(2).build();

        when(productRepository.findTermLengthsOfOnSaleNotYetFinalTerm()).thenReturn(List.of());
        when(productRepository.findAllByStatusAndEndOfTermDeadlineBefore(eq(ProductStatus.ON_SALE), any()))
                .thenReturn(List.of());
        when(endOfTermDecisionRepository.findAllByDecisionAndTakenBackAtIsNullAndDecidedAtBefore(
                eq(EndOfTermChoice.TAKE_BACK), any())).thenReturn(List.of());
    }

    private void stubTermAdvanceCandidates(Product product) {
        when(productRepository.findTermLengthsOfOnSaleNotYetFinalTerm()).thenReturn(List.of(30));
        when(productRepository.findOnSaleNotYetFinalTermStartedBy(eq(30), any())).thenReturn(List.of(product));
    }

    private Product productAtTerm(short term, Instant termStartedAt) {
        return Product.builder().id(PRODUCT_ID).status(ProductStatus.ON_SALE)
                .consignmentReceipt(receipt).currentTerm(term).termStartedAt(termStartedAt).build();
    }

    // ==================== sang kỳ (currentTerm++) ====================

    @Test
    @DisplayName("hết kỳ (đã qua termLengthDays) -> sang kỳ mới, dời lại termStartedAt")
    void advanceTerms_dueTerm_incrementsAndResetsStart() {
        Product product = productAtTerm((short) 1, Instant.now().minus(31, ChronoUnit.DAYS));
        stubTermAdvanceCandidates(product);

        Instant before = Instant.now();
        service.processTermsAndDeadlines();
        Instant after = Instant.now();

        assertThat(product.getCurrentTerm()).isEqualTo((short) 2);
        assertThat(product.getTermStartedAt()).isBetween(before, after);
        verify(productRepository).save(product);
        verify(businessNotifications).product(eq(product), eq(NotificationType.TERM_EXPIRY),
                org.mockito.ArgumentMatchers.contains("2"), org.mockito.ArgumentMatchers.contains("15%"));
    }

    @Test
    @DisplayName("truy vấn ứng viên sang kỳ dùng mốc now - termLengthDays, nới thêm 1 giờ")
    void advanceTerms_queriesCandidatesWithSlackedCutoffPerTermLength() {
        when(productRepository.findTermLengthsOfOnSaleNotYetFinalTerm()).thenReturn(List.of(30, 45));

        Instant before = Instant.now();
        service.processTermsAndDeadlines();
        Instant after = Instant.now();

        ArgumentCaptor<Instant> cutoff30 = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> cutoff45 = ArgumentCaptor.forClass(Instant.class);
        verify(productRepository).findOnSaleNotYetFinalTermStartedBy(eq(30), cutoff30.capture());
        verify(productRepository).findOnSaleNotYetFinalTermStartedBy(eq(45), cutoff45.capture());
        assertThat(cutoff30.getValue()).isBetween(
                before.minus(30, ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS),
                after.minus(30, ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS));
        assertThat(cutoff45.getValue()).isBetween(
                before.minus(45, ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS),
                after.minus(45, ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS));
    }

    @Test
    @DisplayName("ứng viên nằm trong biên nới nhưng chưa thực sự hết kỳ -> vẫn không sang kỳ")
    void advanceTerms_candidateInsideSlackButNotDue_doesNothing() {
        Product product = productAtTerm((short) 1,
                Instant.now().minus(30, ChronoUnit.DAYS).plus(30, ChronoUnit.MINUTES));
        stubTermAdvanceCandidates(product);

        service.processTermsAndDeadlines();

        assertThat(product.getCurrentTerm()).isEqualTo((short) 1);
        verify(productRepository, never()).save(product);
    }

    @Test
    @DisplayName("chưa hết kỳ -> không đổi gì")
    void advanceTerms_notDueYet_doesNothing() {
        Product product = productAtTerm((short) 1, Instant.now().minus(10, ChronoUnit.DAYS));
        stubTermAdvanceCandidates(product);

        service.processTermsAndDeadlines();

        assertThat(product.getCurrentTerm()).isEqualTo((short) 1);
        verify(productRepository, never()).save(product);
    }

    @Test
    @DisplayName("sản phẩm kỳ 2 hết hạn -> lên kỳ 3 (vẫn do job này xử lý, kỳ cuối do job kia lo)")
    void advanceTerms_term2Due_incrementsToTerm3() {
        Product product = productAtTerm((short) 2, Instant.now().minus(30, ChronoUnit.DAYS));
        stubTermAdvanceCandidates(product);

        service.processTermsAndDeadlines();

        assertThat(product.getCurrentTerm()).isEqualTo((short) 3);
        verify(productRepository).save(product);
    }

    // ==================== hết 90 ngày -> mở EndOfTermDecision ====================

    @Test
    @DisplayName("hết 90 ngày (endOfTermDeadline đã qua) -> gỡ khỏi sàn (WAREHOUSE), mở quyết định cuối kỳ")
    void openEndOfTermDecisions_pastDeadline_delistsAndCreatesDecision() {
        Product product = Product.builder().id(PRODUCT_ID).status(ProductStatus.ON_SALE)
                .endOfTermDeadline(Instant.now().minus(1, ChronoUnit.HOURS)).build();
        when(productRepository.findAllByStatusAndEndOfTermDeadlineBefore(eq(ProductStatus.ON_SALE), any()))
                .thenReturn(List.of(product));

        service.processTermsAndDeadlines();

        assertThat(product.getStatus()).isEqualTo(ProductStatus.WAREHOUSE);
        verify(productRepository).save(product);
        verify(endOfTermDecisionService).createDecision(eq(product), any(Instant.class));
    }

    @Test
    @DisplayName("không có sản phẩm nào hết hạn -> không mở quyết định nào")
    void openEndOfTermDecisions_none_doesNothing() {
        service.processTermsAndDeadlines();

        verify(endOfTermDecisionService, never()).createDecision(any(), any());
    }

    @Test
    void overdueUnansweredDecision_marksProductUnclaimedAndNotifiesMember() {
        Product product = Product.builder().id(PRODUCT_ID).status(ProductStatus.WAREHOUSE).build();
        EndOfTermDecision decision = EndOfTermDecision.builder().id(UUID.randomUUID())
                .product(product).decision(null).deadline(Instant.now().minus(1, ChronoUnit.HOURS)).build();
        when(endOfTermDecisionRepository.findOverdueUnansweredWarehouseDecisions(any()))
                .thenReturn(List.of(decision));

        service.processTermsAndDeadlines();

        assertThat(decision.getDecision()).isEqualTo(EndOfTermChoice.UNCLAIMED);
        assertThat(decision.getDecidedAt()).isNotNull();
        assertThat(product.getStatus()).isEqualTo(ProductStatus.UNCLAIMED);
        assertThat(product.getUnclaimedReason())
                .isEqualTo(com.rehome.rehome.entity.enums.UnclaimedReason.END_OF_TERM);
        verify(endOfTermDecisionRepository).save(decision);
        verify(productRepository).save(product);
        verify(businessNotifications).product(eq(product), eq(NotificationType.TERM_EXPIRY), any(), any());
    }

    // ==================== TAKE_BACK quá hạn lấy hàng -> UNCLAIMED ====================

    @Test
    @DisplayName("TAKE_BACK quá 30 ngày chưa đến kho nhận hàng -> Product.status = UNCLAIMED")
    void markUnclaimed_overdueTakeBack_setsProductUnclaimed() {
        Product product = Product.builder().id(PRODUCT_ID).status(ProductStatus.WITHDRAWN).build();
        EndOfTermDecision decision = EndOfTermDecision.builder().id(UUID.randomUUID())
                .product(product).decision(EndOfTermChoice.TAKE_BACK)
                .decidedAt(Instant.now().minus(31, ChronoUnit.DAYS)).build();
        when(endOfTermDecisionRepository.findAllByDecisionAndTakenBackAtIsNullAndDecidedAtBefore(
                eq(EndOfTermChoice.TAKE_BACK), any())).thenReturn(List.of(decision));

        service.processTermsAndDeadlines();

        assertThat(product.getStatus()).isEqualTo(ProductStatus.UNCLAIMED);
        assertThat(product.getUnclaimedReason())
                .isEqualTo(com.rehome.rehome.entity.enums.UnclaimedReason.END_OF_TERM);
        verify(productRepository).save(product);
    }

    @Test
    @DisplayName("TAKE_BACK cua mon da tu thien khong bi job doi lai thanh vo thua nhan")
    void markUnclaimed_donatedProduct_keepsDonatedStatus() {
        Product product = Product.builder().id(PRODUCT_ID).status(ProductStatus.DONATED).build();
        EndOfTermDecision decision = EndOfTermDecision.builder().id(UUID.randomUUID())
                .product(product).decision(EndOfTermChoice.TAKE_BACK)
                .decidedAt(Instant.now().minus(31, ChronoUnit.DAYS)).build();
        when(endOfTermDecisionRepository.findAllByDecisionAndTakenBackAtIsNullAndDecidedAtBefore(
                eq(EndOfTermChoice.TAKE_BACK), any())).thenReturn(List.of(decision));

        service.processTermsAndDeadlines();

        assertThat(product.getStatus()).isEqualTo(ProductStatus.DONATED);
        verify(productRepository, never()).save(product);
    }

    @Test
    @DisplayName("cutoff truyền cho query = now - takeBackPickupDeadlineDays")
    void markUnclaimed_usesConfiguredCutoff() {
        Instant before = Instant.now();
        service.processTermsAndDeadlines();
        Instant after = Instant.now();

        ArgumentCaptor<Instant> cutoffCaptor = ArgumentCaptor.forClass(Instant.class);
        verify(endOfTermDecisionRepository).findAllByDecisionAndTakenBackAtIsNullAndDecidedAtBefore(
                eq(EndOfTermChoice.TAKE_BACK), cutoffCaptor.capture());

        assertThat(cutoffCaptor.getValue())
                .isBetween(before.minus(TAKE_BACK_PICKUP_DEADLINE_DAYS, ChronoUnit.DAYS).minusSeconds(2),
                        after.minus(TAKE_BACK_PICKUP_DEADLINE_DAYS, ChronoUnit.DAYS).plusSeconds(2));
    }

    @Test
    @DisplayName("không có TAKE_BACK nào quá hạn -> không đổi gì")
    void markUnclaimed_none_doesNothing() {
        service.processTermsAndDeadlines();

        verify(productRepository, never()).save(any());
    }

    // ==================== thương lượng giá ký gửi lại ====================

    private EndOfTermDecision proposedDecision(Instant proposalDeadline, Instant reminderSentAt) {
        Product product = Product.builder().id(PRODUCT_ID).status(ProductStatus.WAREHOUSE).build();
        ConsignmentReceipt draft = ConsignmentReceipt.builder().id(UUID.randomUUID())
                .agreedPrice(new BigDecimal("300000")).floorPrice(new BigDecimal("150000")).build();
        return EndOfTermDecision.builder().id(UUID.randomUUID()).product(product)
                .decision(com.rehome.rehome.entity.enums.EndOfTermChoice.RE_CONSIGN).newReceipt(draft)
                .reConsignStatus(com.rehome.rehome.entity.enums.ReConsignStatus.PROPOSED)
                .proposalDeadline(proposalDeadline).proposalReminderSentAt(reminderSentAt).build();
    }

    @Test
    @DisplayName("nhắc Member trước khi hết hạn xác nhận giá ký gửi lại, chỉ nhắc 1 lần")
    void remindReConsignProposals_dueSoon_sendsReminderOnce() {
        EndOfTermDecision decision = proposedDecision(Instant.now().plus(12, ChronoUnit.HOURS), null);
        when(endOfTermDecisionRepository.findDueForProposalReminder(any(), any())).thenReturn(List.of(decision));

        service.processTermsAndDeadlines();

        assertThat(decision.getProposalReminderSentAt()).isNotNull();
        verify(endOfTermDecisionRepository).save(decision);
    }

    @Test
    @DisplayName("quá proposalDeadline mà Member chưa xác nhận -> huỷ biên nhận nháp, chuyển TAKE_BACK/WITHDRAWN")
    void expireReConsignProposals_pastDeadline_voidsDraftAndSetsTakeBack() {
        EndOfTermDecision decision = proposedDecision(Instant.now().minus(1, ChronoUnit.HOURS), null);
        when(endOfTermDecisionRepository.findAllByReConsignStatusAndProposalDeadlineBefore(
                eq(com.rehome.rehome.entity.enums.ReConsignStatus.PROPOSED), any())).thenReturn(List.of(decision));

        service.processTermsAndDeadlines();

        assertThat(decision.getReConsignStatus()).isEqualTo(com.rehome.rehome.entity.enums.ReConsignStatus.EXPIRED);
        assertThat(decision.getDecision()).isEqualTo(com.rehome.rehome.entity.enums.EndOfTermChoice.TAKE_BACK);
        assertThat(decision.getNewReceipt().effectiveStatus())
                .isEqualTo(com.rehome.rehome.entity.enums.ReceiptStatus.VOIDED);
        assertThat(decision.getProduct().getStatus()).isEqualTo(ProductStatus.WITHDRAWN);
        verify(consignmentReceiptRepository).save(decision.getNewReceipt());
        verify(negotiationHistoryRepository).save(any());
    }

    @Test
    @DisplayName("COUNTER_OFFERED quá hạn phản hồi của Moderator -> chỉ log, không tự xử lý")
    void flagOverdueReConsignCounterOffers_overdue_doesNotMutateState() {
        EndOfTermDecision decision = proposedDecision(Instant.now().plus(5, ChronoUnit.DAYS), null);
        decision.setReConsignStatus(com.rehome.rehome.entity.enums.ReConsignStatus.COUNTER_OFFERED);
        decision.setCounteredAt(Instant.now().minus(5, ChronoUnit.DAYS));
        when(endOfTermDecisionRepository.findAllByReConsignStatusAndCounteredAtBefore(
                eq(com.rehome.rehome.entity.enums.ReConsignStatus.COUNTER_OFFERED), any()))
                .thenReturn(List.of(decision));

        service.processTermsAndDeadlines();

        assertThat(decision.getReConsignStatus())
                .isEqualTo(com.rehome.rehome.entity.enums.ReConsignStatus.COUNTER_OFFERED);
        verify(endOfTermDecisionRepository, never()).save(decision);
        verify(productRepository, never()).save(any());
    }
}
