package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.constant.SystemConfigKeys;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.*;
import com.rehome.rehome.entity.marketplace.*;
import com.rehome.rehome.mapper.ProductMapper;
import com.rehome.rehome.repository.*;
import com.rehome.rehome.service.SystemConfigReader;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MyProductNegotiationTest {
    @Mock ProductRepository productRepository;
    @Mock ProductPhotoRepository productPhotoRepository;
    @Mock ProductPriceChangeRepository productPriceChangeRepository;
    @Mock EndOfTermDecisionRepository endOfTermDecisionRepository;
    @Mock ReConsignNegotiationHistoryRepository negotiationHistoryRepository;
    @Mock OrderItemRepository orderItemRepository;
    @Mock ItemWithdrawalRequestRepository itemWithdrawalRequestRepository;
    @Mock DegradedItemCaseRepository degradedItemCaseRepository;
    @Mock SystemConfigReader systemConfigReader;
    @Spy ProductMapper productMapper = new ProductMapper();
    @InjectMocks ProductServiceImpl service;
    UUID memberId;
    Product product;
    EndOfTermDecision decision;

    @BeforeEach void setup() {
        memberId = UUID.randomUUID();
        var receipt = ConsignmentReceipt.builder().id(UUID.randomUUID()).agreedPrice(new BigDecimal("200000"))
                .floorPrice(new BigDecimal("100000")).termLengthDays(30).maxRenewals(2)
                .commissionRateTerm1(new BigDecimal("0.1")).commissionRateTerm2(new BigDecimal("0.15"))
                .commissionRateTerm3(new BigDecimal("0.2")).build();
        product = Product.builder().id("HCM-ASM-TEST").name("Áo sơ mi")
                .member(Account.builder().id(memberId).build()).brand(Brand.builder().name("Brand").build())
                .warehouse(Warehouse.builder().id(UUID.randomUUID()).name("HCM").build())
                .consignmentReceipt(receipt).currentPrice(new BigDecimal("200000")).currentTerm((short) 3)
                .termStartedAt(Instant.now().minusSeconds(90 * 86400L)).status(ProductStatus.WAREHOUSE).build();
        decision = EndOfTermDecision.builder().id(UUID.randomUUID()).product(product).decision(EndOfTermChoice.RE_CONSIGN)
                .deadline(Instant.now().plusSeconds(86400)).decidedAt(Instant.now().minusSeconds(7200))
                .reConsignStatus(ReConsignStatus.COUNTER_OFFERED).proposalDeadline(Instant.now().plusSeconds(3600))
                .counterRoundsUsed(1).memberCounterPrice(new BigDecimal("220000")).memberCounterNote("Đề nghị giá mới")
                .counteredAt(Instant.now().minusSeconds(1800)).moderatorResponse(ReConsignCounterResponseAction.KEEP)
                .moderatorResponseNote("Giữ giá đã đề xuất").respondedAt(Instant.now().minusSeconds(900)).build();
        lenient().when(endOfTermDecisionRepository.findByProductIds(List.of(product.getId()))).thenReturn(List.of(decision));
        lenient().when(systemConfigReader.getInt(SystemConfigKeys.RE_CONSIGN_MAX_COUNTER_ROUNDS, 2)).thenReturn(3);
    }

    @Test void listIncludesNegotiationSnapshotWithoutLoadingHistory() {
        var pageable = PageRequest.of(0, 20);
        when(productRepository.findMine(memberId, null, false, pageable)).thenReturn(new PageImpl<>(List.of(product)));
        var result = service.getMyProducts(memberId, null, false, pageable).getContent().getFirst().getEndOfTermDecision();
        assertThat(result.id()).isEqualTo(decision.getId());
        assertThat(result.reConsignStatus()).isEqualTo(ReConsignStatus.COUNTER_OFFERED);
        assertThat(result.proposalDeadline()).isEqualTo(decision.getProposalDeadline());
        assertThat(result.counterRoundsUsed()).isEqualTo(1);
        assertThat(result.maxCounterRounds()).isEqualTo(3);
        assertThat(result.memberCounterPrice()).isEqualByComparingTo("220000");
        assertThat(result.memberCounterNote()).isEqualTo(decision.getMemberCounterNote());
        assertThat(result.counteredAt()).isEqualTo(decision.getCounteredAt());
        assertThat(result.moderatorResponse()).isEqualTo(ReConsignCounterResponseAction.KEEP);
        assertThat(result.moderatorResponseNote()).isEqualTo(decision.getModeratorResponseNote());
        assertThat(result.respondedAt()).isEqualTo(decision.getRespondedAt());
        assertThat(result.negotiationHistory()).isNull();
        verifyNoInteractions(negotiationHistoryRepository);
        verify(systemConfigReader).getInt(SystemConfigKeys.RE_CONSIGN_MAX_COUNTER_ROUNDS, 2);
    }

    @Test void detailIncludesChronologicalHistoryAndPreservesActionEnums() {
        when(productRepository.findById(product.getId())).thenReturn(Optional.of(product));
        when(negotiationHistoryRepository.findByDecision_IdOrderByCreatedAtAsc(decision.getId())).thenReturn(List.of(
                ReConsignNegotiationHistory.builder().actor(Role.MODERATOR).action(ReConsignNegotiationAction.PROPOSE)
                        .price(new BigDecimal("200000")).note("Giá đề xuất").createdAt(Instant.now().minusSeconds(3600)).build(),
                ReConsignNegotiationHistory.builder().actor(Role.MEMBER).action(ReConsignNegotiationAction.COUNTER_OFFER)
                        .price(new BigDecimal("220000")).note("Thương lượng").createdAt(decision.getCounteredAt()).build()));
        var result = service.getMyProduct(memberId, product.getId()).getEndOfTermDecision();
        assertThat(result.maxCounterRounds()).isEqualTo(3);
        assertThat(result.negotiationHistory()).hasSize(2);
        assertThat(result.negotiationHistory().get(1).actor()).isEqualTo(Role.MEMBER);
        assertThat(result.negotiationHistory().get(1).action()).isEqualTo(ReConsignNegotiationAction.COUNTER_OFFER);
        assertThat(result.negotiationHistory().get(1).price()).isEqualByComparingTo("220000");
        assertThat(result.negotiationHistory().get(1).note()).isEqualTo("Thương lượng");
        verify(negotiationHistoryRepository).findByDecision_IdOrderByCreatedAtAsc(decision.getId());
    }

    @Test void anotherMembersProductDoesNotExposeNegotiationHistory() {
        when(productRepository.findById(product.getId())).thenReturn(Optional.of(product));
        assertThatThrownBy(() -> service.getMyProduct(UUID.randomUUID(), product.getId()))
                .isInstanceOf(com.rehome.rehome.exception.AppException.class);
        verifyNoInteractions(negotiationHistoryRepository);
    }
}
