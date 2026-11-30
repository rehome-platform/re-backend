package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.client.DecartVtonClient;
import com.rehome.rehome.component.LiveTryOnQuotaGuard;
import com.rehome.rehome.component.MembershipQuotaResolver.EffectiveQuota;
import com.rehome.rehome.dto.request.StartLiveTryOnRequest;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.*;
import com.rehome.rehome.entity.marketplace.Category;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.ProductPhoto;
import com.rehome.rehome.entity.tryon.LiveTryOnSession;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.repository.LiveTryOnSessionRepository;
import com.rehome.rehome.repository.ProductPhotoRepository;
import com.rehome.rehome.repository.ProductRepository;
import com.rehome.rehome.service.FileStorageService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LiveTryOnServiceImplTest {
    @Mock LiveTryOnSessionRepository liveTryOnSessionRepository;
    @Mock ProductRepository productRepository;
    @Mock ProductPhotoRepository productPhotoRepository;
    @Mock FileStorageService fileStorageService;
    @Mock DecartVtonClient decartVtonClient;
    @Mock LiveTryOnQuotaGuard quotaGuard;
    @InjectMocks LiveTryOnServiceImpl service;

    Account member;
    Product product;
    LiveTryOnSession session;
    StartLiveTryOnRequest request;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "modelId", "lucy-vton-3.5");
        ReflectionTestUtils.setField(service, "maxSessionSeconds", 10);
        ReflectionTestUtils.setField(service, "tokenTtlSeconds", 30);
        member = Account.builder().id(UUID.randomUUID()).role(Role.MEMBER).build();
        product = Product.builder().id("TOP-TEST-1").name("Áo sơ mi").status(ProductStatus.ON_SALE)
                .category(Category.builder().tryonSlot(TryOnSlot.TOP).build()).build();
        session = LiveTryOnSession.builder().id(UUID.randomUUID()).member(member).product(product)
                .status(LiveTryOnStatus.STARTED).build();
        request = new StartLiveTryOnRequest();
        request.setProductId(product.getId());
    }

    private LiveTryOnQuotaGuard.Usage usage(int seconds) {
        var quota = new EffectiveQuota(null, MembershipTier.FREE, "Free", 2, null, seconds,
                5, null, false, 5, null, null);
        return new LiveTryOnQuotaGuard.Usage(quota, 0, 0, 0);
    }

    private void validProduct() {
        when(productRepository.findWithCategoryByIdIn(List.of(product.getId()))).thenReturn(List.of(product));
        when(productPhotoRepository.findByProduct_IdOrderByDisplayOrderAscIdAsc(product.getId()))
                .thenReturn(List.of(ProductPhoto.builder().product(product)
                        .imageUrl("https://example.test/top.png").isBackgroundRemoved(true).build()));
    }

    @Test
    void startSession_success_reservesBeforeMintingToken() {
        validProduct();
        when(quotaGuard.usage(member.getId())).thenReturn(usage(20));
        when(quotaGuard.reserve(member, product, "lucy-vton-3.5")).thenReturn(session);
        Instant expiry = Instant.now().plusSeconds(30);
        when(decartVtonClient.mintClientToken("lucy-vton-3.5", 30, 20))
                .thenReturn(new DecartVtonClient.TokenResult("test-live-token", expiry));

        var response = service.startSession(member, request);

        assertThat(response.getSessionId()).isEqualTo(session.getId());
        assertThat(response.getApiKey()).isEqualTo("test-live-token");
        assertThat(response.getExpiresAt()).isEqualTo(expiry);
        assertThat(response.getGarmentImageUrl()).isEqualTo("https://example.test/top.png");
        assertThat(response.getMaxDurationSeconds()).isEqualTo(20);
        assertThat(response.getRemainingToday()).isEqualTo(2);
        var ordered = inOrder(quotaGuard, decartVtonClient);
        ordered.verify(quotaGuard).reserve(member, product, "lucy-vton-3.5");
        ordered.verify(decartVtonClient).mintClientToken("lucy-vton-3.5", 30, 20);
    }

    @Test
    void startSession_missingProduct_returnsNotFound() {
        assertError(ErrorCode.PRODUCT_NOT_FOUND);
        verifyNoInteractions(productPhotoRepository, quotaGuard, decartVtonClient);
    }

    @Test
    void startSession_unavailableProduct_rejectsBeforeQuota() {
        product.setStatus(ProductStatus.SOLD);
        when(productRepository.findWithCategoryByIdIn(List.of(product.getId()))).thenReturn(List.of(product));
        assertError(ErrorCode.TRYON_PRODUCT_NOT_AVAILABLE);
        verifyNoInteractions(productPhotoRepository, quotaGuard, decartVtonClient);
    }

    @Test
    void startSession_missingPhoto_rejectsBeforeQuota() {
        when(productRepository.findWithCategoryByIdIn(List.of(product.getId()))).thenReturn(List.of(product));
        assertError(ErrorCode.TRYON_PRODUCT_NOT_AVAILABLE);
        verifyNoInteractions(quotaGuard, decartVtonClient);
    }

    @Test
    void startSession_exhaustedQuota_doesNotMintToken() {
        validProduct();
        when(quotaGuard.usage(member.getId())).thenReturn(usage(20));
        when(quotaGuard.reserve(member, product, "lucy-vton-3.5"))
                .thenThrow(new AppException(ErrorCode.TRYON_LIVE_QUOTA_EXCEEDED));
        assertError(ErrorCode.TRYON_LIVE_QUOTA_EXCEEDED);
        verifyNoInteractions(decartVtonClient);
    }

    @Test
    void startSession_unconfirmedLimit_doesNotMintToken() {
        validProduct();
        when(quotaGuard.usage(member.getId())).thenReturn(usage(20));
        when(quotaGuard.reserve(member, product, "lucy-vton-3.5"))
                .thenThrow(new AppException(ErrorCode.TRYON_LIVE_UNCONFIRMED_LIMIT));
        assertError(ErrorCode.TRYON_LIVE_UNCONFIRMED_LIMIT);
        verifyNoInteractions(decartVtonClient);
    }

    @Test
    void startSession_tokenFailure_marksReservedSessionFailed() {
        validProduct();
        when(quotaGuard.usage(member.getId())).thenReturn(usage(20));
        when(quotaGuard.reserve(member, product, "lucy-vton-3.5")).thenReturn(session);
        when(decartVtonClient.mintClientToken("lucy-vton-3.5", 30, 20))
                .thenThrow(new AppException(ErrorCode.TRYON_LIVE_TOKEN_FAILED));
        when(liveTryOnSessionRepository.findById(session.getId())).thenReturn(Optional.of(session));
        assertError(ErrorCode.TRYON_LIVE_TOKEN_FAILED);
        assertThat(session.getStatus()).isEqualTo(LiveTryOnStatus.FAILED);
        assertThat(session.getCompletedAt()).isNotNull();
        verify(liveTryOnSessionRepository).save(session);
    }

    @Test
    void startSession_durationBelowMinimum_isClampedToTenSeconds() {
        validProduct();
        when(quotaGuard.usage(member.getId())).thenReturn(usage(5));
        when(quotaGuard.reserve(member, product, "lucy-vton-3.5")).thenReturn(session);
        when(decartVtonClient.mintClientToken("lucy-vton-3.5", 30, 10))
                .thenReturn(new DecartVtonClient.TokenResult("test-live-token", Instant.now().plusSeconds(30)));
        assertThat(service.startSession(member, request).getMaxDurationSeconds()).isEqualTo(10);
        verify(decartVtonClient).mintClientToken("lucy-vton-3.5", 30, 10);
    }

    private void assertError(ErrorCode code) {
        assertThatThrownBy(() -> service.startSession(member, request)).isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(code);
    }
}
