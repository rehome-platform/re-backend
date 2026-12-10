package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.client.GhnShippingFeeCalculator;
import com.rehome.rehome.dto.request.CreateProductRequest;
import com.rehome.rehome.dto.request.PriceReductionRequest;
import com.rehome.rehome.dto.response.*;
import com.rehome.rehome.dto.request.DonateProductRequest;
import com.rehome.rehome.entity.auth.OrganizationProfile;
import com.rehome.rehome.entity.enums.CampaignStatus;
import com.rehome.rehome.entity.enums.DegradedItemChoice;
import com.rehome.rehome.entity.enums.EndOfTermChoice;
import com.rehome.rehome.entity.marketplace.Campaign;
import com.rehome.rehome.service.ItemWithdrawalRequestService;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.DonationStatus;
import com.rehome.rehome.entity.enums.ItemWithdrawalStatus;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.enums.TryOnSlot;
import com.rehome.rehome.entity.marketplace.Brand;
import com.rehome.rehome.entity.marketplace.Category;
import com.rehome.rehome.entity.marketplace.ConsignmentForm;
import com.rehome.rehome.entity.marketplace.ConsignmentReceipt;
import com.rehome.rehome.entity.marketplace.DegradedItemCase;
import com.rehome.rehome.entity.marketplace.ItemWithdrawalRequest;
import com.rehome.rehome.entity.marketplace.EndOfTermDecision;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.ProductPriceChange;
import com.rehome.rehome.entity.marketplace.ProductPhoto;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.BadRequestException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.mapper.ProductMapper;
import com.rehome.rehome.repository.*;
import com.rehome.rehome.service.SkuLabelPdfService;
import com.rehome.rehome.service.SystemConfigReader;
import com.rehome.rehome.constant.SystemConfigKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@SuppressWarnings({"unchecked", "rawtypes"})
class ProductServiceImplTest {
    @Mock private com.rehome.rehome.repository.ReConsignNegotiationHistoryRepository negotiationHistoryRepository;
    @Mock com.rehome.rehome.component.ProductListCache productListCache;
    @Mock ReturnRequestRepository returnRequestRepository;

    @Test void skuLookupIncludesPendingReturnAndHidesItOnceDegradedOrHandled() {
        Product p = inventoryProduct("RETURNED-1", "Returned", ProductStatus.RETURNED, "100000", 30);
        Account actor = inventoryModerator();
        p.setWarehouse(actor.getWarehouse());
        p.setBrand(com.rehome.rehome.entity.marketplace.Brand.builder().name("Brand").build());
        p.setCategory(com.rehome.rehome.entity.marketplace.Category.builder().name("Category").build());
        when(productRepository.findById(p.getId())).thenReturn(Optional.of(p));
        var reference = mock(ReturnRequestRepository.ProductReturnReference.class);
        UUID returnId = UUID.randomUUID();
        when(reference.getProductId()).thenReturn(p.getId());
        when(reference.getReturnRequestId()).thenReturn(returnId);
        when(reference.getStatus()).thenReturn(com.rehome.rehome.entity.enums.ReturnRequestStatus.VALID);
        when(returnRequestRepository.findLatestReturnsByProductIds(List.of(p.getId()))).thenReturn(List.of(reference));
        assertThat(service.getBySku(actor, p.getId()).getPendingReturnRequestId()).isEqualTo(returnId);
        when(reference.getDegraded()).thenReturn(true);
        assertThat(service.getBySku(actor, p.getId()).getPendingReturnRequestId()).isNull();
        when(reference.getDegraded()).thenReturn(false);
        when(reference.getItemAction()).thenReturn(com.rehome.rehome.entity.enums.ReturnedItemAction.RELIST);
        assertThat(service.getBySku(actor, p.getId()).getPendingReturnRequestId()).isNull();
        when(reference.getItemAction()).thenReturn(null);
        when(reference.getStatus()).thenReturn(com.rehome.rehome.entity.enums.ReturnRequestStatus.INVALID);
        assertThat(service.getBySku(actor, p.getId()).getPendingReturnRequestId()).isNull();
    }

    @Test void inventoryIncludesPendingValidReturnIdOnlyForReturnedProducts() {
        Product returned = inventoryProduct("RETURNED-1", "Returned", ProductStatus.RETURNED, "100000", 30);
        Product sold = inventoryProduct("SOLD-1", "Sold", ProductStatus.SOLD, "100000", 30);
        var reference = mock(ReturnRequestRepository.ProductReturnReference.class);
        UUID returnId = UUID.randomUUID();
        when(reference.getProductId()).thenReturn(returned.getId());
        when(reference.getReturnRequestId()).thenReturn(returnId);
        when(reference.getStatus()).thenReturn(com.rehome.rehome.entity.enums.ReturnRequestStatus.VALID);
        when(returnRequestRepository.findLatestReturnsByProductIds(List.of(returned.getId())))
                .thenReturn(List.of(reference));
        stubInventory(new PageImpl<>(List.of(returned, sold)));
        var response = service.getInventory(inventoryModerator(), null, false, 0, 20);
        assertThat(response.getContent().get(0).getPendingReturnRequestId()).isEqualTo(returnId);
        assertThat(response.getContent().get(1).getPendingReturnRequestId()).isNull();
        verify(returnRequestRepository, times(1)).findLatestReturnsByProductIds(List.of(returned.getId()));
    }
    @org.mockito.Mock private com.rehome.rehome.component.BusinessNotifications businessNotifications;


    @Mock ProductRepository productRepository;
    @Mock ProductPhotoRepository productPhotoRepository;
    @Mock ProductMapper productMapper;
    @Mock SkuLabelPdfService skuLabelPdfService;

    // Trước đây thiếu @Mock nên bị null
    @Mock EndOfTermDecisionRepository endOfTermDecisionRepository;

    @Mock ConsignmentReceiptRepository receiptRepository;
    @Mock CategoryRepository categoryRepository;
    @Mock BrandRepository brandRepository;
    @Mock GhnShippingFeeCalculator ghnShippingFeeCalculator;

    // getMyProducts / getMyProduct dùng thêm hai repository này
    @Mock ProductPriceChangeRepository productPriceChangeRepository;
    @Mock SystemConfigReader systemConfigReader;
    @Mock OrderItemRepository orderItemRepository;
    // /products/mine gắn thêm yêu cầu rút đang chờ và ca hàng xuống cấp đang chờ quyết định
    @Mock ItemWithdrawalRequestRepository itemWithdrawalRequestRepository;
    @Mock DegradedItemCaseRepository degradedItemCaseRepository;

    // donate() (POST /products/{id}/donate)
    @Mock MemberProfileRepository memberProfileRepository;
    @Mock DonationRepository donationRepository;
    @Mock com.rehome.rehome.repository.CampaignRepository campaignRepository;
    @Mock com.rehome.rehome.service.ItemWithdrawalRequestService itemWithdrawalRequestService;
    @Mock com.rehome.rehome.service.QueueService queueService;
    @Mock com.rehome.rehome.service.NotificationService notificationService;
    @Mock com.rehome.rehome.component.AuditLogger auditLogger;
    // Ưu tiên hiển thị "Nổi bật" của gói VIP - mock không làm gì = Member không có gói
    @Mock com.rehome.rehome.component.FeaturedListingManager featuredListingManager;


    @InjectMocks ProductServiceImpl service;

    private Account moderator;

    private final UUID memberId = UUID.randomUUID();
    private final Pageable pageable = PageRequest.of(0, 20);

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String PRODUCT_ID = "Q7-AK-000845";

    private Account owner;
    private Product product;

    @BeforeEach
    void setUp() {
        org.springframework.test.util.ReflectionTestUtils.setField(service, "productCatalogReader",
                new com.rehome.rehome.service.ProductCatalogReader(productRepository, productPhotoRepository));

        when(productListCache.getOrLoad(any(), any())).thenAnswer(inv ->
                ((java.util.function.Supplier<?>) inv.getArgument(1)).get());
        moderator = Account.builder()
                .id(UUID.randomUUID())
                .role(Role.MODERATOR)
                .build();

        stubRepositoryPage(Page.empty());
        // Mặc định giảm giá tối đa 1 lần/ngày như cấu hình mặc định của Admin
        stubMaxPriceChangesPerDay(1);
        owner = Account.builder()
                .id(UUID.randomUUID())
                .role(Role.MEMBER)
                .build();

        ConsignmentReceipt receipt = ConsignmentReceipt.builder()
                .floorPrice(new BigDecimal("100000.00"))
                .build();

        product = Product.builder()
                .id(PRODUCT_ID)
                .member(owner)
                .consignmentReceipt(receipt)
                .currentPrice(new BigDecimal("300000.00"))
                .status(ProductStatus.ON_SALE)
                .termStartedAt(Instant.now())
                .build();
    }

    private PriceReductionRequest request(String newPrice) {
        PriceReductionRequest req = new PriceReductionRequest();
        req.setNewPrice(new BigDecimal(newPrice));
        return req;
    }

    private void stubMaxPriceChangesPerDay(int max) {
        when(systemConfigReader.getInt(eq(SystemConfigKeys.MAX_PRICE_CHANGES_PER_DAY), anyInt())).thenReturn(max);
    }

    // Số lần sản phẩm đã đổi giá trong ngày hôm nay (đếm từ lịch sử product_price_changes)
    private void stubPriceChangesToday(long count) {
        when(productPriceChangeRepository.countByProduct_IdAndChangedAtGreaterThanEqualAndChangedAtLessThan(
                eq(PRODUCT_ID), any(Instant.class), any(Instant.class))).thenReturn(count);
    }

    private void stubFindProduct() {
        when(productRepository.findByIdForUpdate(PRODUCT_ID)).thenReturn(Optional.of(product));
    }

    private void assertError(ErrorCode expected, Runnable action) {
        AppException ex = assertThrows(AppException.class, action::run);
        assertEquals(expected, ex.getErrorCode());
        verify(productRepository, never()).save(any());
    }

    // ==================== API 23: reducePrice ====================

    @Test
    @DisplayName("Giảm giá thành công: cập nhật currentPrice và lastPriceReducedOn")
    void reducePrice_success() {
        stubFindProduct();

        PriceReductionResponse res = service.reducePrice(owner, PRODUCT_ID, request("200000"));

        assertEquals(0, new BigDecimal("200000.00").compareTo(res.getCurrentPrice()));
        assertEquals(0, new BigDecimal("200000.00").compareTo(product.getCurrentPrice()));
        assertEquals(LocalDate.now(VN_ZONE), product.getLastPriceReducedOn());
        verify(productRepository).save(product);
    }

    @Test
    @DisplayName("Giá mới bằng đúng giá sàn thì vẫn được phép")
    void reducePrice_equalToFloorPrice_success() {
        stubFindProduct();

        PriceReductionResponse res = service.reducePrice(owner, PRODUCT_ID, request("100000"));

        assertEquals(0, new BigDecimal("100000.00").compareTo(res.getCurrentPrice()));
        verify(productRepository).save(product);
    }

    @Test
    @DisplayName("Lần giảm gần nhất là hôm qua thì hôm nay giảm tiếp được")
    void reducePrice_lastReducedYesterday_success() {
        product.setLastPriceReducedOn(LocalDate.now(VN_ZONE).minusDays(1));
        stubFindProduct();

        service.reducePrice(owner, PRODUCT_ID, request("250000"));

        assertEquals(LocalDate.now(VN_ZONE), product.getLastPriceReducedOn());
        verify(productRepository).save(product);
    }

    @Test
    @DisplayName("Giá mới được làm tròn 2 chữ số thập phân (HALF_UP)")
    void reducePrice_roundsToTwoDecimals() {
        stubFindProduct();

        PriceReductionResponse res = service.reducePrice(owner, PRODUCT_ID, request("200000.555"));

        assertEquals(new BigDecimal("200000.56"), res.getCurrentPrice());
    }

    @Test
    @DisplayName("Không phải MEMBER -> NOT_MEMBER_ACCOUNT, không đụng DB")
    void reducePrice_notMember() {
        AppException ex = assertThrows(AppException.class,
                () -> service.reducePrice(moderator, PRODUCT_ID, request("200000")));

        assertEquals(ErrorCode.NOT_MEMBER_ACCOUNT, ex.getErrorCode());
        verifyNoInteractions(productRepository);
    }

    @Test
    @DisplayName("Không tìm thấy sản phẩm -> PRODUCT_NOT_FOUND")
    void reducePrice_productNotFound() {
        when(productRepository.findByIdForUpdate(PRODUCT_ID)).thenReturn(Optional.empty());

        assertError(ErrorCode.PRODUCT_NOT_FOUND,
                () -> service.reducePrice(owner, PRODUCT_ID, request("200000")));
    }

    @Test
    @DisplayName("Sản phẩm của Member khác -> PRODUCT_FORBIDDEN")
    void reducePrice_notOwner() {
        Account other = Account.builder().id(UUID.randomUUID()).role(Role.MEMBER).build();
        stubFindProduct();

        assertError(ErrorCode.PRODUCT_FORBIDDEN,
                () -> service.reducePrice(other, PRODUCT_ID, request("200000")));
    }

    @Test
    @DisplayName("Sản phẩm không ON_SALE -> PRODUCT_NOT_ON_SALE")
    void reducePrice_notOnSale() {
        product.setStatus(ProductStatus.SOLD);
        stubFindProduct();

        assertError(ErrorCode.PRODUCT_NOT_ON_SALE,
                () -> service.reducePrice(owner, PRODUCT_ID, request("200000")));
    }

    @Test
    @DisplayName("Giá mới bằng giá hiện tại -> INVALID_NEW_PRICE")
    void reducePrice_equalToCurrentPrice() {
        stubFindProduct();

        assertError(ErrorCode.INVALID_NEW_PRICE,
                () -> service.reducePrice(owner, PRODUCT_ID, request("300000")));
    }

    @Test
    @DisplayName("Giá mới cao hơn giá hiện tại -> INVALID_NEW_PRICE")
    void reducePrice_higherThanCurrentPrice() {
        stubFindProduct();

        assertError(ErrorCode.INVALID_NEW_PRICE,
                () -> service.reducePrice(owner, PRODUCT_ID, request("350000")));
    }

    @Test
    @DisplayName("Giá mới thấp hơn giá sàn -> BELOW_FLOOR_PRICE")
    void reducePrice_belowFloorPrice() {
        stubFindProduct();

        assertError(ErrorCode.BELOW_FLOOR_PRICE,
                () -> service.reducePrice(owner, PRODUCT_ID, request("99999.99")));
    }

    @Test
    @DisplayName("Đã giảm giá hôm nay -> PRICE_CHANGE_LIMIT_REACHED")
    void reducePrice_alreadyReducedToday() {
        stubPriceChangesToday(1);
        stubFindProduct();

        assertError(ErrorCode.PRICE_CHANGE_LIMIT_REACHED,
                () -> service.reducePrice(owner, PRODUCT_ID, request("200000")));
    }

    @Test
    @DisplayName("Giá hợp lệ nhưng đã giảm hôm nay: giá sản phẩm không bị đổi")
    void reducePrice_limitReached_priceUnchanged() {
        stubPriceChangesToday(1);
        stubFindProduct();

        assertThrows(AppException.class,
                () -> service.reducePrice(owner, PRODUCT_ID, request("200000")));

        assertEquals(0, new BigDecimal("300000.00").compareTo(product.getCurrentPrice()));
    }

    @Test
    @DisplayName("Admin cho phép 3 lần/ngày: đã giảm 2 lần thì lần thứ 3 vẫn được")
    void reducePrice_underConfiguredLimit_success() {
        stubMaxPriceChangesPerDay(3);
        stubPriceChangesToday(2);
        stubFindProduct();

        PriceReductionResponse res = service.reducePrice(owner, PRODUCT_ID, request("200000"));

        assertEquals(0, new BigDecimal("200000.00").compareTo(res.getCurrentPrice()));
        verify(productRepository).save(product);
    }

    @Test
    @DisplayName("Admin cho phép 3 lần/ngày: đã giảm đủ 3 lần -> PRICE_CHANGE_LIMIT_REACHED")
    void reducePrice_atConfiguredLimit_rejected() {
        stubMaxPriceChangesPerDay(3);
        stubPriceChangesToday(3);
        stubFindProduct();

        assertError(ErrorCode.PRICE_CHANGE_LIMIT_REACHED,
                () -> service.reducePrice(owner, PRODUCT_ID, request("200000")));
    }

    // ==================== getProducts ====================

    private void stubRepositoryPage(Page<Product> page) {
        when(productRepository.findAll(ArgumentMatchers.<Specification<Product>>any(), any(Pageable.class)))
                .thenReturn(page);
    }

    private Product product(String id, String name) {
        Product p = mock(Product.class, RETURNS_DEEP_STUBS);
        when(p.getId()).thenReturn(id);
        when(p.getName()).thenReturn(name);
        when(p.getBrand().getName()).thenReturn("Nike");
        when(p.getCategory().getName()).thenReturn("Áo");
        when(p.getSize()).thenReturn("M");
        when(p.getConditionNote()).thenReturn("Còn 90%");
        when(p.getConsignmentReceipt().getAgreedPrice()).thenReturn(new BigDecimal("100000"));
        when(p.getCurrentPrice()).thenReturn(new BigDecimal("60000"));
        return p;
    }

    private ProductPhoto photo(String productId, String url) {
        ProductPhoto ph = mock(ProductPhoto.class, RETURNS_DEEP_STUBS);
        when(ph.getProduct().getId()).thenReturn(productId);
        when(ph.getImageUrl()).thenReturn(url);
        return ph;
    }

    /** Gọi service với PageResponse.from bị mock, trả về Page đã map để kiểm tra nội dung. */
    private Page callAndCapture(BigDecimal min, BigDecimal max, int page, int size) {
        try (MockedStatic<PageResponse> mocked = mockStatic(PageResponse.class)) {
            mocked.when(() -> PageResponse.from(any(Page.class))).thenReturn(mock(PageResponse.class));

            service.getProducts("áo", null, null, min, max, null, null, page, size, null);

            ArgumentCaptor<Page> captor = ArgumentCaptor.forClass(Page.class);
            mocked.verify(() -> PageResponse.from(captor.capture()));
            return captor.getValue();
        }
    }

    @Test
    void getProducts_capsClientPageSizeAtFifty() {
        stubRepositoryPage(new PageImpl<>(List.of()));
        service.getProducts(null, null, null, null, null, null, null, 0, Integer.MAX_VALUE, null);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(productRepository).findAll(ArgumentMatchers.<Specification<Product>>any(), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(50);
    }

    @Test
    void getProducts_priceMinGreaterThanMax_throws() {
        assertThatThrownBy(() -> service.getProducts(null, null, null,
                new BigDecimal("200"), new BigDecimal("100"), null, null, 0, 10, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("priceMin không được lớn hơn priceMax.");

        verifyNoInteractions(productRepository, productPhotoRepository);
    }

    @Test
    void getProducts_mapsFieldsAndUsesFirstPhotoAsThumbnail() {
        Product p1 = product("p1", "Áo A");
        Product p2 = product("p2", "Áo B"); // không có ảnh
        stubRepositoryPage(new PageImpl<>(List.of(p1, p2)));
        ProductPhoto first = photo("p1", "first.jpg");
        ProductPhoto second = photo("p1", "second.jpg");
        when(productPhotoRepository.findByProduct_IdInOrderByDisplayOrderAscIdAsc(List.of("p1", "p2")))
                .thenReturn(List.of(first, second));

        Page mapped = callAndCapture(new BigDecimal("1"), new BigDecimal("2"), 2, 10);

        @SuppressWarnings("unchecked")
        List<ProductSummaryResponse> content = ((List<com.rehome.rehome.component.ProductListCache.Item>)
                mapped.getContent()).stream().map(com.rehome.rehome.component.ProductListCache.Item::summary).toList();
        assertThat(content).hasSize(2);
        assertThat(content.get(0))
                .extracting("id", "name", "thumbnailUrl", "brandName", "categoryName",
                        "size", "condition", "originalPrice", "currentPrice")
                .containsExactly("p1", "Áo A", "first.jpg", "Nike", "Áo",
                        "M", "Còn 90%", new BigDecimal("100000"), new BigDecimal("60000"));
        assertThat(content.get(1)).extracting("id", "thumbnailUrl").containsExactly("p2", null);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(productRepository).findAll(ArgumentMatchers.<Specification<Product>>any(), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(10);
        assertThat(pageable.getValue().getSort().isUnsorted()).isTrue();
    }

    @Test
    void getProducts_sharesOneCacheKeyAcrossViewers_andComputesIsMinePerViewer() {
        UUID ownerId = UUID.randomUUID();
        ProductSummaryResponse cachedSummary = ProductSummaryResponse.builder()
                .id("p1").name("Áo A").currentPrice(new BigDecimal("60000")).featured(true).build();
        PageResponse<com.rehome.rehome.component.ProductListCache.Item> sharedPage = new PageResponse<>(
                List.of(new com.rehome.rehome.component.ProductListCache.Item(cachedSummary, ownerId)), 0, 20, 1, 1);
        doReturn(sharedPage).when(productListCache).getOrLoad(any(), any());

        PageResponse<ProductSummaryResponse> asOwner =
                service.getProducts(null, null, null, null, null, null, null, 0, 20, ownerId);
        PageResponse<ProductSummaryResponse> asOtherMember =
                service.getProducts(null, null, null, null, null, null, null, 0, 20, UUID.randomUUID());
        PageResponse<ProductSummaryResponse> anonymous =
                service.getProducts(null, null, null, null, null, null, null, 0, 20, null);

        assertThat(asOwner.getContent().get(0).getIsMine()).isTrue();
        assertThat(asOtherMember.getContent().get(0).getIsMine()).isFalse();
        assertThat(anonymous.getContent().get(0).getIsMine()).isFalse();
        assertThat(asOwner.getContent().get(0))
                .extracting("id", "name", "currentPrice", "featured")
                .containsExactly("p1", "Áo A", new BigDecimal("60000"), true);
        assertThat(asOwner).extracting("page", "size", "totalElements", "totalPages")
                .containsExactly(0, 20, 1L, 1);
        assertThat(cachedSummary.getIsMine()).isNull();

        ArgumentCaptor<com.rehome.rehome.component.ProductListCache.Key> keys =
                ArgumentCaptor.forClass(com.rehome.rehome.component.ProductListCache.Key.class);
        verify(productListCache, times(3)).getOrLoad(keys.capture(), any());
        assertThat(keys.getAllValues()).containsOnly(keys.getAllValues().get(0));
    }

    @Test
    void getProducts_negativePageAndZeroSize_areClamped() {
        callAndCapture(null, null, -5, 0);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(productRepository).findAll(ArgumentMatchers.<Specification<Product>>any(), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(1);
    }

    @Test
    void getProducts_onlyPriceMin_noValidationError() {
        Page mapped = callAndCapture(new BigDecimal("100"), null, 0, 10);
        assertThat(mapped.getContent()).isEmpty();
    }

    @Test
    void getProducts_onlyPriceMax_noValidationError() {
        Page mapped = callAndCapture(null, new BigDecimal("100"), 0, 10);
        assertThat(mapped.getContent()).isEmpty();
    }

    @Test
    void getProducts_priceMinEqualsMax_isAllowed() {
        Page mapped = callAndCapture(new BigDecimal("100"), new BigDecimal("100"), 0, 10);
        assertThat(mapped.getContent()).isEmpty();
    }

    // ==================== getProductDetail ====================

    @Test
    void getProductDetail_mapsAllFields() {
        UUID warehouseId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        Instant inspectionDate = Instant.parse("2026-01-10T00:00:00Z");
        Product p = mock(Product.class, RETURNS_DEEP_STUBS);
        when(p.getId()).thenReturn("p1");
        when(p.getName()).thenReturn("Áo A");
        when(p.getCurrentPrice()).thenReturn(new BigDecimal("60000"));
        when(p.getConsignmentReceipt().getAgreedPrice()).thenReturn(new BigDecimal("100000"));
        when(p.getConsignmentReceipt().getConfirmedAt()).thenReturn(inspectionDate);
        when(p.getStatus()).thenReturn(ProductStatus.ON_SALE);
        when(p.getBrand().getName()).thenReturn("Nike");
        when(p.getCategory().getId()).thenReturn(categoryId);
        when(p.getCategory().getName()).thenReturn("Áo");
        when(p.getCategory().getTryonSlot()).thenReturn(TryOnSlot.TOP);
        when(p.getSize()).thenReturn("M");
        when(p.getConditionNote()).thenReturn("Còn 90%");
        when(p.getWarehouse().getId()).thenReturn(warehouseId);
        when(p.getWarehouse().getName()).thenReturn("Kho Q7");
        when(productRepository.findWithDetailsById("p1")).thenReturn(Optional.of(p));
        ProductPhoto photoA = photo("p1", "a.jpg");
        ProductPhoto photoB = photo("p1", "b.jpg");
        when(productPhotoRepository.findByProduct_IdOrderByDisplayOrderAscIdAsc("p1"))
                .thenReturn(List.of(photoA, photoB));

        ProductDetailResponse result = service.getProductDetail("p1", null);

        assertThat(result.getId()).isEqualTo("p1");
        assertThat(result.getName()).isEqualTo("Áo A");
        assertThat(result.getCurrentPrice()).isEqualTo(new BigDecimal("60000"));
        assertThat(result.getOriginalPrice()).isEqualTo(new BigDecimal("100000"));
        assertThat(result.getStatus()).isEqualTo(ProductStatus.ON_SALE);
        assertThat(result.getBrandName()).isEqualTo("Nike");
        assertThat(result.getCategoryId()).isEqualTo(categoryId);
        assertThat(result.getCategoryName()).isEqualTo("Áo");
        assertThat(result.getTryonSlot()).isEqualTo(TryOnSlot.TOP);
        assertThat(result.getSize()).isEqualTo("M");
        assertThat(result.getCondition()).isEqualTo("Còn 90%");
        assertThat(result.getDescription()).isNull();
        assertThat(result.getInspectionDate()).isEqualTo(inspectionDate);
        assertThat(result.getWarehouseId()).isEqualTo(warehouseId);
        assertThat(result.getWarehouseName()).isEqualTo("Kho Q7");
        assertThat(result.getPhotos()).containsExactly("a.jpg", "b.jpg");
    }

    // Sửa: service đã ném AppException(PRODUCT_NOT_FOUND) thay vì IllegalArgumentException
    @Test
    void getProductDetail_notFound_throwsAppException() {
        when(productRepository.findWithDetailsById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getProductDetail("missing", null))
                .isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode())
                        .isEqualTo(ErrorCode.PRODUCT_NOT_FOUND));

        verifyNoInteractions(productPhotoRepository);
    }

    // ==================== getMyProducts ====================

    private Product buildProduct(String id, ProductStatus status) {
        return Product.builder()
                .id(id)
                .name("Áo sơ mi Zara trắng")
                .status(status)
                .currentTerm((short) 1)
                .termStartedAt(Instant.parse("2026-09-13T08:10:00Z"))
                .endOfTermDeadline(Instant.parse("2026-10-13T08:10:00Z"))
                .build();
    }

    private MyProductResponse buildResponse(String id, ProductStatus status) {
        return MyProductResponse.builder()
                .id(id)
                .productName("Áo sơ mi Zara trắng")
                .status(status)
                .currentTerm((short) 1)
                .termStartedAt(Instant.parse("2026-09-13T08:10:00Z"))
                .endOfTermDeadline(Instant.parse("2026-10-13T08:10:00Z"))
                .build();
    }

    private ProductPhoto photoOf(Product product, String url) {
        ProductPhoto photo = mock(ProductPhoto.class);
        when(photo.getProduct()).thenReturn(product);
        when(photo.getImageUrl()).thenReturn(url);
        return photo;
    }

    @Test
    @DisplayName("getMyProducts: có status -> lọc theo status, ghép ảnh đầu và map đúng DTO")
    void getMyProducts_withStatus_returnsMappedPage() {
        Product product = buildProduct("Q7-AK-000845", ProductStatus.ON_SALE);
        MyProductResponse dto = buildResponse("Q7-AK-000845", ProductStatus.ON_SALE);
        Page<Product> repoPage = new PageImpl<>(List.of(product), pageable, 1);

        when(productRepository.findMine(memberId, ProductStatus.ON_SALE, false, pageable))
                .thenReturn(repoPage);

        // Tạo mock ảnh trước khi stub repository
        ProductPhoto photo = photoOf(product, "https://img/a.jpg");

        when(productPhotoRepository.findByProduct_IdInOrderByDisplayOrderAscIdAsc(List.of("Q7-AK-000845")))
                .thenReturn(List.of(photo));

        when(endOfTermDecisionRepository.findByProductIds(List.of("Q7-AK-000845")))
                .thenReturn(List.of());

        when(orderItemRepository.findActiveByProductIds(List.of("Q7-AK-000845")))
                .thenReturn(List.of());

        when(productMapper.toMyProduct(product, "https://img/a.jpg", null, null, null, null))
                .thenReturn(dto);

        Page<MyProductResponse> result =
                service.getMyProducts(memberId, ProductStatus.ON_SALE, false, pageable);

        assertEquals(1, result.getTotalElements());
        assertEquals(1, result.getTotalPages());
        assertEquals(0, result.getNumber());
        assertEquals(20, result.getSize());
        assertSame(dto, result.getContent().get(0));
        assertEquals("Q7-AK-000845", result.getContent().get(0).getId());
        assertEquals(ProductStatus.ON_SALE, result.getContent().get(0).getStatus());

        verify(productRepository, times(1))
                .findMine(memberId, ProductStatus.ON_SALE, false, pageable);

        verify(productMapper, times(1))
                .toMyProduct(product, "https://img/a.jpg", null, null, null, null);
    }

    @Test
    @DisplayName("getMyProducts: status = null -> truyền null xuống repository (lấy tất cả)")
    void getMyProducts_nullStatus_passesNullToRepository() {
        Product p1 = buildProduct("Q7-AK-000845", ProductStatus.ON_SALE);
        Product p2 = buildProduct("Q7-AK-000846", ProductStatus.WITHDRAWN);
        MyProductResponse d1 = buildResponse("Q7-AK-000845", ProductStatus.ON_SALE);
        MyProductResponse d2 = buildResponse("Q7-AK-000846", ProductStatus.WITHDRAWN);
        Page<Product> repoPage = new PageImpl<>(List.of(p1, p2), pageable, 2);

        when(productRepository.findMine(eq(memberId), isNull(), eq(false), eq(pageable)))
                .thenReturn(repoPage);
        when(productMapper.toMyProduct(eq(p1), any(), any(), any(), any(), any())).thenReturn(d1);
        when(productMapper.toMyProduct(eq(p2), any(), any(), any(), any(), any())).thenReturn(d2);

        Page<MyProductResponse> result = service.getMyProducts(memberId, null, false, pageable);

        assertEquals(2, result.getContent().size());
        assertEquals(d1, result.getContent().get(0));
        assertEquals(d2, result.getContent().get(1));
        verify(productRepository).findMine(memberId, null, false, pageable);
    }

    @Test
    @DisplayName("getMyProducts: pendingDecision = true -> truyền cờ này xuống repository (lọc hàng chờ quyết định cuối kỳ)")
    void getMyProducts_pendingDecision_passesFlagToRepository() {
        when(productRepository.findMine(memberId, null, true, pageable)).thenReturn(Page.empty());

        service.getMyProducts(memberId, null, true, pageable);

        verify(productRepository).findMine(memberId, null, true, pageable);
    }

    @Test
    @DisplayName("getMyProducts: không có sản phẩm -> trả page rỗng, không gọi mapper và không query dữ liệu phụ")
    void getMyProducts_noProducts_returnsEmptyPage() {
        Page<Product> emptyPage = new PageImpl<>(List.of(), pageable, 0);

        when(productRepository.findMine(memberId, ProductStatus.WITHDRAWN, false, pageable))
                .thenReturn(emptyPage);

        Page<MyProductResponse> result =
                service.getMyProducts(memberId, ProductStatus.WITHDRAWN, false, pageable);

        assertTrue(result.isEmpty());
        assertEquals(0, result.getTotalElements());
        verifyNoInteractions(productMapper, productPhotoRepository, endOfTermDecisionRepository, orderItemRepository);
    }

    @Test
    @DisplayName("getMyProducts: giữ nguyên thông tin phân trang từ repository")
    void getMyProducts_keepsPagingInfo() {
        Pageable page1 = PageRequest.of(1, 1);
        Product product = buildProduct("Q7-AK-000846", ProductStatus.RESERVED);
        MyProductResponse dto = buildResponse("Q7-AK-000846", ProductStatus.RESERVED);
        Page<Product> repoPage = new PageImpl<>(List.of(product), page1, 3);

        when(productRepository.findMine(memberId, ProductStatus.RESERVED, false, page1))
                .thenReturn(repoPage);
        when(productMapper.toMyProduct(eq(product), any(), any(), any(), any(), any())).thenReturn(dto);

        Page<MyProductResponse> result =
                service.getMyProducts(memberId, ProductStatus.RESERVED, false, page1);

        assertEquals(1, result.getNumber());
        assertEquals(1, result.getSize());
        assertEquals(3, result.getTotalElements());
        assertEquals(3, result.getTotalPages());
    }

    @Test
    @DisplayName("getMyProducts: sản phẩm có nhiều ảnh -> lấy ảnh đầu tiên (đã sắp theo displayOrder)")
    void getMyProducts_multiplePhotos_usesFirst() {
        Product product = buildProduct("Q7-AK-000845", ProductStatus.ON_SALE);

        when(productRepository.findMine(memberId, null, false, pageable))
                .thenReturn(new PageImpl<>(List.of(product), pageable, 1));

        // Tạo hai ảnh trước khi stub repository
        ProductPhoto firstPhoto = photoOf(product, "first.jpg");
        ProductPhoto secondPhoto = photoOf(product, "second.jpg");

        when(productPhotoRepository.findByProduct_IdInOrderByDisplayOrderAscIdAsc(List.of("Q7-AK-000845")))
                .thenReturn(List.of(firstPhoto, secondPhoto));

        service.getMyProducts(memberId, null, false, pageable);

        verify(productMapper).toMyProduct(product, "first.jpg", null, null, null, null);
    }

    @Test
    @DisplayName("getMyProducts: có quyết định cuối kỳ -> lấy bản ghi đầu (mới nhất) của sản phẩm")
    void getMyProducts_endOfTermDecision_usesFirstRow() {
        Product product = buildProduct("Q7-AK-000845", ProductStatus.ON_SALE);
        EndOfTermDecision newest = EndOfTermDecision.builder()
                .product(product).deadline(Instant.parse("2026-12-19T00:00:00Z")).build();
        EndOfTermDecision older = EndOfTermDecision.builder()
                .product(product).deadline(Instant.parse("2026-11-19T00:00:00Z")).build();
        when(productRepository.findMine(memberId, null, false, pageable))
                .thenReturn(new PageImpl<>(List.of(product), pageable, 1));
        when(endOfTermDecisionRepository.findByProductIds(List.of("Q7-AK-000845")))
                .thenReturn(List.of(newest, older));

        service.getMyProducts(memberId, null, false, pageable);

        verify(productMapper).toMyProduct(product, null, newest, null, null, null);
    }

    @Test
    @DisplayName("getMyProducts: chỉ sản phẩm SOLD mới được gắn đơn hàng")
    void getMyProducts_orderAttachedOnlyWhenSold() {
        Product sold = buildProduct("Q7-AK-000845", ProductStatus.SOLD);
        Product onSale = buildProduct("Q7-AK-000846", ProductStatus.ON_SALE);
        Order order = Order.builder().id(UUID.randomUUID()).orderNo("OD-2026-000012").build();
        OrderItem soldItem = OrderItem.builder().product(sold).order(order).build();
        OrderItem onSaleItem = OrderItem.builder().product(onSale).order(order).build();

        List<String> ids = List.of("Q7-AK-000845", "Q7-AK-000846");
        when(productRepository.findMine(memberId, null, false, pageable))
                .thenReturn(new PageImpl<>(List.of(sold, onSale), pageable, 2));
        when(orderItemRepository.findActiveByProductIds(ids)).thenReturn(List.of(soldItem, onSaleItem));

        service.getMyProducts(memberId, null, false, pageable);

        verify(productMapper).toMyProduct(sold, null, null, soldItem, null, null);
        verify(productMapper).toMyProduct(onSale, null, null, null, null, null);
    }

    // ==================== getMyProduct ====================

    private Product ownedProduct(ProductStatus status, short currentTerm, Instant termStartedAt) {
        BigDecimal agreed = new BigDecimal("450000");
        ConsignmentReceipt receipt = ConsignmentReceipt.builder()
                .agreedPrice(agreed)
                .commissionRateTerm1(new BigDecimal("0.15"))
                .commissionRateTerm2(new BigDecimal("0.20"))
                .commissionRateTerm3(new BigDecimal("0.25"))
                .termLengthDays(30)
                .build();
        return Product.builder()
                .id("Q7-AK-000845")
                .name("Áo khoác Uniqlo")
                .member(owner)
                .consignmentReceipt(receipt)
                .status(status)
                .currentTerm(currentTerm)
                .termStartedAt(termStartedAt)
                .build();
    }

    @Test
    @DisplayName("getMyProduct: không tìm thấy -> PRODUCT_NOT_FOUND")
    void getMyProduct_notFound_throws() {
        when(productRepository.findById("missing")).thenReturn(Optional.empty());

        AppException ex = assertThrows(AppException.class, () -> service.getMyProduct(owner.getId(), "missing"));

        assertEquals(ErrorCode.PRODUCT_NOT_FOUND, ex.getErrorCode());
        verifyNoInteractions(productMapper);
    }

    @Test
    @DisplayName("getMyProduct: không phải chủ hàng -> PRODUCT_FORBIDDEN")
    void getMyProduct_notOwner_throwsForbidden() {
        Product p = ownedProduct(ProductStatus.ON_SALE, (short) 1, Instant.now());
        when(productRepository.findById("Q7-AK-000845")).thenReturn(Optional.of(p));

        AppException ex = assertThrows(AppException.class,
                () -> service.getMyProduct(UUID.randomUUID(), "Q7-AK-000845"));

        assertEquals(ErrorCode.PRODUCT_FORBIDDEN, ex.getErrorCode());
        verifyNoInteractions(productMapper);
    }

    @Test
    @DisplayName("getMyProduct: chủ hàng -> ghép ảnh, quyết định cuối kỳ, lịch sử đổi giá và lịch sử kỳ vào mapper")
    void getMyProduct_success_passesAllPiecesToMapper() {
        Instant termStart = Instant.parse("2026-10-20T00:00:00Z");

        Product p = ownedProduct(ProductStatus.ON_SALE, (short) 1, termStart);

        ProductPriceChange change = ProductPriceChange.builder()
                .changedAt(Instant.parse("2026-10-25T09:00:00Z"))
                .oldPrice(new BigDecimal("450000"))
                .newPrice(new BigDecimal("400000"))
                .build();

        EndOfTermDecision decision = EndOfTermDecision.builder()
                .product(p)
                .deadline(Instant.parse("2026-12-19T00:00:00Z"))
                .build();

        MyProductResponse dto = buildResponse("Q7-AK-000845", ProductStatus.ON_SALE);

        when(productRepository.findById("Q7-AK-000845"))
                .thenReturn(Optional.of(p));

        when(productPriceChangeRepository.findByProduct_IdOrderByChangedAtAsc("Q7-AK-000845"))
                .thenReturn(List.of(change));

        // Tạo ảnh trước khi stub repository
        ProductPhoto photo = photoOf(p, "https://img/a.jpg");

        when(productPhotoRepository.findByProduct_IdInOrderByDisplayOrderAscIdAsc(List.of("Q7-AK-000845")))
                .thenReturn(List.of(photo));

        when(endOfTermDecisionRepository.findByProductIds(List.of("Q7-AK-000845")))
                .thenReturn(List.of(decision));

        when(productMapper.toMyProductDetail(
                eq(p),
                eq("https://img/a.jpg"),
                eq(decision),
                isNull(),
                isNull(),
                isNull(),
                anyList(),
                anyList()
        )).thenReturn(dto);

        MyProductResponse result = service.getMyProduct(owner.getId(), "Q7-AK-000845");

        assertSame(dto, result);

        ArgumentCaptor<List> changes = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<List> terms = ArgumentCaptor.forClass(List.class);

        verify(productMapper).toMyProductDetail(
                eq(p),
                eq("https://img/a.jpg"),
                eq(decision),
                isNull(),
                isNull(),
                isNull(),
                changes.capture(),
                terms.capture()
        );

        assertEquals(1, changes.getValue().size());
        assertEquals(1, terms.getValue().size());
    }

    @Test
    @DisplayName("getMyProduct: sản phẩm SOLD -> lấy đơn đang hoạt động; không SOLD -> không tra đơn")
    void getMyProduct_orderOnlyWhenSold() {
        Product sold = ownedProduct(ProductStatus.SOLD, (short) 1, Instant.now());
        Order order = Order.builder().id(UUID.randomUUID()).orderNo("OD-2026-000012").build();
        OrderItem orderItem = OrderItem.builder().product(sold).order(order).build();   // MỚI: tách ra biến
        when(productRepository.findById("Q7-AK-000845")).thenReturn(Optional.of(sold));
        when(orderItemRepository.findActiveByProductIds(List.of("Q7-AK-000845")))
                .thenReturn(List.of(orderItem));

        service.getMyProduct(owner.getId(), "Q7-AK-000845");

        verify(productMapper).toMyProductDetail(
                eq(sold), any(), any(), eq(orderItem), any(), any(), anyList(), anyList());

        Product onSale = ownedProduct(ProductStatus.ON_SALE, (short) 1, Instant.now());
        when(productRepository.findById("Q7-AK-000845")).thenReturn(Optional.of(onSale));

        service.getMyProduct(owner.getId(), "Q7-AK-000845");

        verify(orderItemRepository, times(1)).findActiveByProductIds(anyList());
    }

    @Test
    @DisplayName("getMyProduct: kỳ 2 -> termHistory có 2 kỳ, giá mỗi kỳ là giá có hiệu lực lúc kỳ đó bắt đầu")
    void getMyProduct_termHistory_priceAtEachTermStart() {
        Instant termStart = Instant.parse("2026-11-19T00:00:00Z");   // kỳ 2 bắt đầu
        Product p = ownedProduct(ProductStatus.ON_SALE, (short) 2, termStart);
        BigDecimal agreed = p.getConsignmentReceipt().getAgreedPrice();
        BigDecimal reduced = new BigDecimal("400000");
        // đổi giá 10 ngày trước khi kỳ 2 bắt đầu = trong kỳ 1 (kỳ 1 bắt đầu cách kỳ 2 đúng 30 ngày)
        ProductPriceChange change = ProductPriceChange.builder()
                .changedAt(termStart.minus(Duration.ofDays(10)))
                .oldPrice(agreed).newPrice(reduced).build();
        when(productRepository.findById("Q7-AK-000845")).thenReturn(Optional.of(p));
        when(productPriceChangeRepository.findByProduct_IdOrderByChangedAtAsc("Q7-AK-000845"))
                .thenReturn(List.of(change));

        service.getMyProduct(owner.getId(), "Q7-AK-000845");

        ArgumentCaptor<List> terms = ArgumentCaptor.forClass(List.class);
        verify(productMapper).toMyProductDetail(
                eq(p), any(), any(), any(), any(), any(), anyList(), terms.capture());
        List<MyProductResponse.TermInfo> history = terms.getValue();
        assertEquals(2, history.size());
        assertThat(history).extracting("price").containsExactly(agreed, reduced);
    }

    // =====================================================================
    // create (API 37)
    // =====================================================================

    private final UUID receiptId = UUID.randomUUID();

    private ConsignmentReceipt receiptOf(Instant confirmedAt) {
        Account member = Account.builder().id(UUID.randomUUID()).build();
        Warehouse warehouse = Warehouse.builder().id(UUID.randomUUID()).code("Q7").build();
        moderator.setWarehouse(warehouse);   // Moderator chỉ nhập kho biên nhận thuộc kho mình
        Category category = Category.builder().id(UUID.randomUUID()).code("AK").build();
        ConsignmentForm form = ConsignmentForm.builder()
                .id(UUID.randomUUID())
                .member(member)
                .warehouse(warehouse)
                .category(category)
                .brand(new Brand())
                .description("Mô tả Member tự khai")
                .build();

        return ConsignmentReceipt.builder()
                .id(receiptId)
                .receiptNo("KG-2026-000001")
                .consignmentForm(form)
                .member(member)
                .warehouse(warehouse)
                .conditionNote("Áo còn mới 90%, không lẹi")
                .agreedPrice(new BigDecimal("220000.00"))
                .floorPrice(new BigDecimal("110000.00"))
                .withdrawalFee(new BigDecimal("20000"))
                .confirmedAt(confirmedAt)
                .build();
    }

    private CreateProductRequest createRequest(List<String> photos) {
        CreateProductRequest r = new CreateProductRequest();
        r.setReceiptId(receiptId);
        r.setName("  Áo sơ mi Zara trắng  ");
        r.setSize("M");
        r.setPhotoUrls(photos);
        return r;
    }

    /** Stub happy path; save() trả đúng đối tượng được truyền vào. */
    private void givenConfirmedReceipt(ConsignmentReceipt receipt) {
        when(receiptRepository.findByIdForUpdate(receiptId)).thenReturn(Optional.of(receipt));
        when(productRepository.existsByConsignmentReceiptId(receiptId)).thenReturn(false);
        when(productRepository.nextSkuSequence()).thenReturn(845L);
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static void assertCreateError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(expected));
    }

    @Test
    void create_success_buildsOnSaleProductFromReceipt() {
        ConsignmentReceipt receipt = receiptOf(Instant.now());
        givenConfirmedReceipt(receipt);
        Instant before = Instant.now();

        CreateProductRequest stockIn = createRequest(List.of("https://cdn.rehome.vn/uploads/ao1.jpg"));
        stockIn.setColor("  Trắng  ");
        stockIn.setDescription("  Áo cotton trắng  ");
        ProductResponse res = service.create(stockIn, moderator);

        Instant after = Instant.now();
        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(captor.capture());
        Product p = captor.getValue();

        assertThat(res.getId()).isEqualTo("Q7-AK-000845");
        assertThat(res.getName()).isEqualTo("Áo sơ mi Zara trắng");   // đã trim
        assertThat(res.getStatus()).isEqualTo(ProductStatus.ON_SALE);

        assertThat(p.getId()).isEqualTo("Q7-AK-000845");
        assertThat(p.getConsignmentReceipt()).isSameAs(receipt);
        assertThat(p.getMember()).isSameAs(receipt.getMember());
        assertThat(p.getWarehouse()).isSameAs(receipt.getWarehouse());
        assertThat(p.getCategory()).isSameAs(receipt.getConsignmentForm().getCategory());
        assertThat(p.getBrand()).isSameAs(receipt.getConsignmentForm().getBrand());
        verifyNoInteractions(categoryRepository, brandRepository);
        assertThat(p.getSize()).isEqualTo("M");
        assertThat(p.getColor()).isEqualTo("Trắng");
        assertThat(p.getDescription()).isEqualTo("Áo cotton trắng");
        assertThat(p.getCurrentPrice()).isEqualByComparingTo("220000");
        assertThat(p.getStatus()).isEqualTo(ProductStatus.ON_SALE);
        assertThat(p.getCurrentTerm()).isEqualTo((short) 1);

        // 30 ngày x (2 lần gia hạn + 1) = 90 ngày
        assertThat(p.getTermStartedAt()).isBetween(before, after);
        assertThat(p.getEndOfTermDeadline())
                .isBetween(before.plus(Duration.ofDays(90)), after.plus(Duration.ofDays(90)));
    }

    @Test
    void create_usesModeratorCategoryAndBrandForProductSkuAndTryonSlot() {
        ConsignmentReceipt receipt = receiptOf(Instant.now());
        givenConfirmedReceipt(receipt);
        Category originalCategory = receipt.getConsignmentForm().getCategory();
        Brand originalBrand = receipt.getConsignmentForm().getBrand();
        Category correctedCategory = Category.builder().id(UUID.randomUUID()).code("QN")
                .name("Quần").tryonSlot(TryOnSlot.BOTTOM).build();
        Brand correctedBrand = Brand.builder().id(UUID.randomUUID()).name("Corrected brand").build();
        CreateProductRequest request = createRequest(null);
        request.setCategoryId(correctedCategory.getId());
        request.setBrandId(correctedBrand.getId());
        when(categoryRepository.findById(correctedCategory.getId())).thenReturn(Optional.of(correctedCategory));
        when(brandRepository.findById(correctedBrand.getId())).thenReturn(Optional.of(correctedBrand));

        ProductResponse response = service.create(request, moderator);

        ArgumentCaptor<Product> saved = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(saved.capture());
        Product created = saved.getValue();
        assertThat(response.getId()).isEqualTo("Q7-QN-000845");
        assertThat(created.getCategory()).isSameAs(correctedCategory);
        assertThat(created.getBrand()).isSameAs(correctedBrand);
        assertThat(receipt.getConsignmentForm().getCategory()).isSameAs(originalCategory);
        assertThat(receipt.getConsignmentForm().getBrand()).isSameAs(originalBrand);
        verify(categoryRepository).findById(correctedCategory.getId());
        verify(brandRepository).findById(correctedBrand.getId());
        when(productRepository.findWithDetailsById(created.getId())).thenReturn(Optional.of(created));
        ProductDetailResponse detail = service.getProductDetail(created.getId(), null);
        assertThat(detail.getCategoryId()).isEqualTo(correctedCategory.getId());
        assertThat(detail.getCategoryName()).isEqualTo("Quần");
        assertThat(detail.getTryonSlot()).isEqualTo(TryOnSlot.BOTTOM);
        assertThat(detail.getBrandName()).isEqualTo("Corrected brand");
    }

    @Test
    void create_categoryOverrideKeepsFormBrandWhenBrandIdIsOmitted() {
        ConsignmentReceipt receipt = receiptOf(Instant.now());
        givenConfirmedReceipt(receipt);
        Category corrected = Category.builder().id(UUID.randomUUID()).code("QN").build();
        CreateProductRequest request = createRequest(null);
        request.setCategoryId(corrected.getId());
        when(categoryRepository.findById(corrected.getId())).thenReturn(Optional.of(corrected));

        ProductResponse response = service.create(request, moderator);

        ArgumentCaptor<Product> saved = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(saved.capture());
        assertThat(response.getId()).isEqualTo("Q7-QN-000845");
        assertThat(saved.getValue().getCategory()).isSameAs(corrected);
        assertThat(saved.getValue().getBrand()).isSameAs(receipt.getConsignmentForm().getBrand());
        verifyNoInteractions(brandRepository);
    }

    @Test
    void create_brandOverrideKeepsFormCategoryAndSkuPrefixWhenCategoryIdIsOmitted() {
        ConsignmentReceipt receipt = receiptOf(Instant.now());
        givenConfirmedReceipt(receipt);
        Brand corrected = Brand.builder().id(UUID.randomUUID()).name("Corrected brand").build();
        CreateProductRequest request = createRequest(null);
        request.setBrandId(corrected.getId());
        when(brandRepository.findById(corrected.getId())).thenReturn(Optional.of(corrected));

        ProductResponse response = service.create(request, moderator);

        ArgumentCaptor<Product> saved = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(saved.capture());
        assertThat(response.getId()).isEqualTo("Q7-AK-000845");
        assertThat(saved.getValue().getCategory()).isSameAs(receipt.getConsignmentForm().getCategory());
        assertThat(saved.getValue().getBrand()).isSameAs(corrected);
        verifyNoInteractions(categoryRepository);
    }

    @Test
    void create_identicalCategoryAndBrandIdsReuseFormReferencesWithoutQueries() {
        ConsignmentReceipt receipt = receiptOf(Instant.now());
        receipt.getConsignmentForm().getBrand().setId(UUID.randomUUID());
        givenConfirmedReceipt(receipt);
        CreateProductRequest request = createRequest(null);
        request.setCategoryId(receipt.getConsignmentForm().getCategory().getId());
        request.setBrandId(receipt.getConsignmentForm().getBrand().getId());

        ProductResponse response = service.create(request, moderator);

        ArgumentCaptor<Product> saved = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(saved.capture());
        assertThat(response.getId()).isEqualTo("Q7-AK-000845");
        assertThat(saved.getValue().getCategory()).isSameAs(receipt.getConsignmentForm().getCategory());
        assertThat(saved.getValue().getBrand()).isSameAs(receipt.getConsignmentForm().getBrand());
        verifyNoInteractions(categoryRepository, brandRepository);
    }

    @Test
    void create_unknownCategoryRejectsBeforeSkuAllocationOrSaving() {
        givenConfirmedReceipt(receiptOf(Instant.now()));
        CreateProductRequest request = createRequest(List.of("photo.jpg"));
        UUID unknownCategory = UUID.randomUUID();
        request.setCategoryId(unknownCategory);
        when(categoryRepository.findById(unknownCategory)).thenReturn(Optional.empty());

        assertCreateError(() -> service.create(request, moderator), ErrorCode.CATEGORY_NOT_FOUND);

        verify(productRepository, never()).nextSkuSequence();
        verify(productRepository, never()).save(any());
        verifyNoInteractions(brandRepository, productPhotoRepository, featuredListingManager, auditLogger,
                businessNotifications);
    }

    @Test
    void create_unknownBrandRejectsBeforeSkuAllocationOrSaving() {
        givenConfirmedReceipt(receiptOf(Instant.now()));
        CreateProductRequest request = createRequest(List.of("photo.jpg"));
        UUID unknownBrand = UUID.randomUUID();
        request.setBrandId(unknownBrand);
        when(brandRepository.findById(unknownBrand)).thenReturn(Optional.empty());

        assertCreateError(() -> service.create(request, moderator), ErrorCode.BRAND_NOT_FOUND);

        verify(productRepository, never()).nextSkuSequence();
        verify(productRepository, never()).save(any());
        verifyNoInteractions(categoryRepository, productPhotoRepository, featuredListingManager, auditLogger,
                businessNotifications);
    }

    @Test
    void create_conditionNoteComesFromReceipt_notFromMemberDescription() {
        givenConfirmedReceipt(receiptOf(Instant.now()));

        service.create(createRequest(null), moderator);

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(captor.capture());
        assertThat(captor.getValue().getConditionNote()).isEqualTo("Áo còn mới 90%, không lẹi");
    }

    @Test
    void create_endOfTermDeadline_usesReceiptSnapshot() {
        ConsignmentReceipt receipt = receiptOf(Instant.now());
        receipt.setTermLengthDays(60);
        receipt.setMaxRenewals(1);          // 60 x (1 + 1) = 120 ngày
        givenConfirmedReceipt(receipt);
        Instant before = Instant.now();

        service.create(createRequest(null), moderator);

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(captor.capture());
        assertThat(captor.getValue().getEndOfTermDeadline())
                .isAfterOrEqualTo(before.plus(Duration.ofDays(120)))
                .isBefore(before.plus(Duration.ofDays(121)));
    }

    @Test
    void create_photos_keepOrder_andAreNotBackgroundRemoved() {
        givenConfirmedReceipt(receiptOf(Instant.now()));

        service.create(createRequest(List.of("u0.jpg", "u1.jpg", "u2.jpg")), moderator);

        ArgumentCaptor<List<ProductPhoto>> captor = ArgumentCaptor.forClass(List.class);
        verify(productPhotoRepository).saveAll(captor.capture());
        List<ProductPhoto> photos = captor.getValue();

        assertThat(photos).hasSize(3);
        for (int i = 0; i < 3; i++) {
            assertThat(photos.get(i).getImageUrl()).isEqualTo("u" + i + ".jpg");
            assertThat(photos.get(i).getDisplayOrder()).isEqualTo(i);          // 0 = ảnh đại diện
            assertThat(photos.get(i).getIsBackgroundRemoved()).isFalse();
        }
    }

    @Test
    void create_nullOrEmptyPhotos_doesNotSavePhotos() {
        givenConfirmedReceipt(receiptOf(Instant.now()));

        service.create(createRequest(null), moderator);
        service.create(createRequest(List.of()), moderator);

        verify(productPhotoRepository, never()).saveAll(any());
    }

    @Test
    void create_skuPadsSequenceToSixDigits() {
        when(receiptRepository.findByIdForUpdate(receiptId)).thenReturn(Optional.of(receiptOf(Instant.now())));
        when(productRepository.existsByConsignmentReceiptId(receiptId)).thenReturn(false);
        when(productRepository.nextSkuSequence()).thenReturn(1L);
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.create(createRequest(null), moderator).getId()).isEqualTo("Q7-AK-000001");
    }

    @Test
    void create_receiptNotFound_throws404() {
        when(receiptRepository.findByIdForUpdate(receiptId)).thenReturn(Optional.empty());

        assertCreateError(() -> service.create(createRequest(null), moderator), ErrorCode.RECEIPT_NOT_FOUND);

        verify(productRepository, never()).save(any());
    }

    @Test
    void create_receiptNotConfirmed_throws409() {
        when(receiptRepository.findByIdForUpdate(receiptId)).thenReturn(Optional.of(receiptOf(null)));

        assertCreateError(() -> service.create(createRequest(null), moderator), ErrorCode.RECEIPT_NOT_CONFIRMED);

        verify(productRepository, never()).save(any());
    }

    @Test
    void create_receiptAlreadyHasProduct_throws409() {
        when(receiptRepository.findByIdForUpdate(receiptId)).thenReturn(Optional.of(receiptOf(Instant.now())));
        when(productRepository.existsByConsignmentReceiptId(receiptId)).thenReturn(true);

        assertCreateError(() -> service.create(createRequest(null), moderator), ErrorCode.RECEIPT_ALREADY_HAS_PRODUCT);

        verify(productRepository, never()).save(any());
        verify(productPhotoRepository, never()).saveAll(any());
    }

    // ---------- getShippingFeePreview ----------

    @Test
    void getShippingFeePreview_throwsNotFound_whenProductDoesNotExist() {
        when(productRepository.findById("P-404")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getShippingFeePreview("P-404", "Phường Bến Nghé", "TP.HCM"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy sản phẩm.");
    }

    @Test
    void getShippingFeePreview_throwsBadRequest_whenWardNameIsBlank() {
        Warehouse warehouse = Warehouse.builder().id(UUID.randomUUID()).name("Kho Quận 7").build();
        Product product = Product.builder().id("P-001").warehouse(warehouse).build();
        when(productRepository.findById("P-001")).thenReturn(Optional.of(product));

        assertThatThrownBy(() -> service.getShippingFeePreview("P-001", "  ", "TP.HCM"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("wardName và provinceName là bắt buộc.");

        verifyNoInteractions(ghnShippingFeeCalculator);
    }

    @Test
    void getShippingFeePreview_returnsFeeFromCalculator_onSuccess() {
        Warehouse warehouse = Warehouse.builder().id(UUID.randomUUID()).name("Kho Quận 7").build();
        Product product = Product.builder().id("P-001").warehouse(warehouse).build();
        when(productRepository.findById("P-001")).thenReturn(Optional.of(product));
        when(ghnShippingFeeCalculator.calculate(eq(warehouse), eq("Phường Bến Nghé"), eq("TP.HCM")))
                .thenReturn(new BigDecimal("19500"));

        ShippingFeePreviewResponse response = service.getShippingFeePreview("P-001", "Phường Bến Nghé", "TP.HCM");

        assertThat(response.getProductId()).isEqualTo("P-001");
        assertThat(response.getWarehouseId()).isEqualTo(warehouse.getId().toString());
        assertThat(response.getWarehouseName()).isEqualTo("Kho Quận 7");
        assertThat(response.getShippingFee()).isEqualTo(new BigDecimal("19500"));
    }

    // ------------------------------------------------------------------
    // /products/mine: gắn yêu cầu rút đang chờ và ca hàng xuống cấp đang chờ quyết định
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getMyProducts: gắn withdrawalRequest + degradedCase, mỗi loại một query cho cả trang")
    void getMyProducts_attachesWithdrawalAndDegradedCase() {
        Product p1 = buildProduct("Q7-AK-000845", ProductStatus.WITHDRAWN);
        Product p2 = buildProduct("Q7-AK-000846", ProductStatus.ON_SALE);
        Page<Product> repoPage = new PageImpl<>(List.of(p1, p2), pageable, 2);
        List<String> ids = List.of("Q7-AK-000845", "Q7-AK-000846");

        ItemWithdrawalRequest withdrawal = ItemWithdrawalRequest.builder()
                .id(UUID.randomUUID())
                .product(p1)
                .status(ItemWithdrawalStatus.PENDING_PICKUP)
                .pickupDeadline(Instant.parse("2026-11-08T00:00:00Z"))
                .build();
        DegradedItemCase degradedCase = DegradedItemCase.builder()
                .id(UUID.randomUUID())
                .product(p2)
                .build();

        when(productRepository.findMine(memberId, null, false, pageable)).thenReturn(repoPage);
        when(itemWithdrawalRequestRepository.findByProductIdsAndStatusIn(
                ids, List.of(ItemWithdrawalStatus.PENDING_APPROVAL, ItemWithdrawalStatus.PENDING_PICKUP)))
                .thenReturn(List.of(withdrawal));
        when(degradedItemCaseRepository.findOpenByProductIds(ids)).thenReturn(List.of(degradedCase));

        service.getMyProducts(memberId, null, false, pageable);

        // Món nào có gì thì nhận đúng cái đó, món còn lại nhận null
        verify(productMapper).toMyProduct(eq(p1), any(), any(), any(), eq(withdrawal), isNull());
        verify(productMapper).toMyProduct(eq(p2), any(), any(), any(), isNull(), eq(degradedCase));

        // Một query cho cả trang, không phải mỗi món một query
        verify(itemWithdrawalRequestRepository, times(1))
                .findByProductIdsAndStatusIn(
                        ids, List.of(ItemWithdrawalStatus.PENDING_APPROVAL, ItemWithdrawalStatus.PENDING_PICKUP));
        verify(degradedItemCaseRepository, times(1)).findOpenByProductIds(ids);
    }

    @Test
    @DisplayName("getMyProduct: gắn withdrawalRequest + degradedCase cho món đang xem")
    void getMyProduct_attachesWithdrawalAndDegradedCase() {
        Product p = ownedProduct(ProductStatus.WITHDRAWN, (short) 1, Instant.now());
        ItemWithdrawalRequest withdrawal = ItemWithdrawalRequest.builder()
                .id(UUID.randomUUID())
                .product(p)
                .status(ItemWithdrawalStatus.PENDING_PICKUP)
                .build();
        DegradedItemCase degradedCase = DegradedItemCase.builder()
                .id(UUID.randomUUID())
                .product(p)
                .build();

        when(productRepository.findById("Q7-AK-000845")).thenReturn(Optional.of(p));
        when(itemWithdrawalRequestRepository.findByProductIdsAndStatusIn(
                List.of("Q7-AK-000845"),
                List.of(ItemWithdrawalStatus.PENDING_APPROVAL, ItemWithdrawalStatus.PENDING_PICKUP)))
                .thenReturn(List.of(withdrawal));
        when(degradedItemCaseRepository.findOpenByProductIds(List.of("Q7-AK-000845")))
                .thenReturn(List.of(degradedCase));

        service.getMyProduct(owner.getId(), "Q7-AK-000845");

        verify(productMapper).toMyProductDetail(
                eq(p), any(), any(), any(), eq(withdrawal), eq(degradedCase), anyList(), anyList());
        // Đã có ca mở thì không cần tra ca mới nhất
        verify(degradedItemCaseRepository, never()).findFirstByProduct_IdOrderByCreatedAtDesc(any());
    }

    @ParameterizedTest
    @EnumSource(value = ProductStatus.class, names = {"PLATFORM_OWNED", "WITHDRAWN", "UNCLAIMED"})
    @DisplayName("getMyProduct: không còn ca mở -> trả ca hàng hỏng mới nhất (đã quyết định) cho món đã kết thúc")
    void getMyProduct_fallsBackToLatestDecidedCase_whenNoOpenCase(ProductStatus status) {
        Product p = ownedProduct(status, (short) 1, Instant.now());
        DegradedItemCase decided = DegradedItemCase.builder()
                .id(UUID.randomUUID())
                .product(p)
                .choice(DegradedItemChoice.FULL_COMPENSATION)
                .paidAmount(new BigDecimal("400000"))
                .decidedAt(Instant.parse("2026-11-20T03:00:00Z"))
                .build();

        when(productRepository.findById("Q7-AK-000845")).thenReturn(Optional.of(p));
        when(degradedItemCaseRepository.findOpenByProductIds(List.of("Q7-AK-000845"))).thenReturn(List.of());
        when(degradedItemCaseRepository.findFirstByProduct_IdOrderByCreatedAtDesc("Q7-AK-000845"))
                .thenReturn(Optional.of(decided));

        service.getMyProduct(owner.getId(), "Q7-AK-000845");

        verify(productMapper).toMyProductDetail(
                eq(p), any(), any(), any(), any(), eq(decided), anyList(), anyList());
    }

    @Test
    @DisplayName("getMyProduct: món đang bán không có ca mở -> không tra ca cũ, degradedCase null")
    void getMyProduct_noFallback_forActiveProduct() {
        Product p = ownedProduct(ProductStatus.ON_SALE, (short) 1, Instant.now());

        when(productRepository.findById("Q7-AK-000845")).thenReturn(Optional.of(p));
        when(degradedItemCaseRepository.findOpenByProductIds(List.of("Q7-AK-000845"))).thenReturn(List.of());

        service.getMyProduct(owner.getId(), "Q7-AK-000845");

        verify(degradedItemCaseRepository, never()).findFirstByProduct_IdOrderByCreatedAtDesc(any());
        verify(productMapper).toMyProductDetail(
                eq(p), any(), any(), any(), any(), isNull(), anyList(), anyList());
    }

    /** Món đủ brand/kho/biên nhận để chạy được ProductMapper thật (không mock). */
    private Product mappableProduct() {
        Product p = ownedProduct(ProductStatus.WITHDRAWN, (short) 1, Instant.parse("2026-09-13T08:10:00Z"));
        p.setBrand(Brand.builder().id(UUID.randomUUID()).name("Uniqlo").build());
        p.setWarehouse(Warehouse.builder().id(UUID.randomUUID()).name("Kho Q7").build());
        p.setCurrentPrice(new BigDecimal("400000"));
        return p;
    }

    @Test
    @DisplayName("ProductMapper: withdrawalRequest/degradedCase null khi món không có gì đang chờ")
    void mapper_nullRefs_whenNothingPending() {
        Product p = mappableProduct();

        MyProductResponse res = new ProductMapper().toMyProduct(p, null, null, null, null, null);

        assertNull(res.getWithdrawalRequest());
        assertNull(res.getDegradedCase());
    }

    @Test
    @DisplayName("ProductMapper: map đúng id/status/pickupDeadline và decisionDeadline luôn null")
    void mapper_mapsRefFields() {
        Product p = mappableProduct();
        UUID withdrawalId = UUID.randomUUID();
        UUID caseId = UUID.randomUUID();
        Instant deadline = Instant.parse("2026-11-08T00:00:00Z");

        MyProductResponse res = new ProductMapper().toMyProduct(p, null, null, null,
                ItemWithdrawalRequest.builder()
                        .id(withdrawalId)
                        .status(ItemWithdrawalStatus.PENDING_PICKUP)
                        .pickupDeadline(deadline)
                        .build(),
                DegradedItemCase.builder().id(caseId).build());

        assertEquals(withdrawalId, res.getWithdrawalRequest().id());
        assertEquals("PENDING_PICKUP", res.getWithdrawalRequest().status());
        assertEquals(deadline, res.getWithdrawalRequest().pickupDeadline());

        assertEquals(caseId, res.getDegradedCase().id());
        assertEquals("PENDING_DECISION", res.getDegradedCase().status());
        // F-036 chưa có hạn quyết định
        assertNull(res.getDegradedCase().decisionDeadline());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "UNCLAIMED, DEGRADED_NOT_PICKED_UP, DEGRADED_NOT_PICKED_UP",
            "UNCLAIMED, DEGRADED_NO_DECISION, DEGRADED_NO_DECISION",
            "UNCLAIMED, END_OF_TERM, END_OF_TERM",
            "DONATED, END_OF_TERM, END_OF_TERM",
            "ON_SALE, END_OF_TERM, "})
    @DisplayName("ProductMapper: unclaimedReason chỉ trả khi UNCLAIMED/DONATED")
    void mapper_unclaimedReason(ProductStatus status, com.rehome.rehome.entity.enums.UnclaimedReason stored,
                                com.rehome.rehome.entity.enums.UnclaimedReason expected) {
        Product p = mappableProduct();
        p.setStatus(status);
        p.setUnclaimedReason(stored);

        MyProductResponse res = new ProductMapper().toMyProduct(p, null, null, null, null, null);

        assertEquals(expected, res.getUnclaimedReason());
    }

    @Test
    @DisplayName("ProductMapper: quá hạn lấy món hỏng -> UNCLAIMED/DEGRADED_NOT_PICKED_UP kèm degradedCase có paidAmount")
    void mapper_degradedNotPickedUp_keepsCaseWithPaidAmount() {
        Product p = mappableProduct();
        p.setStatus(ProductStatus.UNCLAIMED);
        p.setUnclaimedReason(com.rehome.rehome.entity.enums.UnclaimedReason.DEGRADED_NOT_PICKED_UP);
        Instant pickupDeadline = Instant.parse("2026-12-01T00:00:00Z");
        DegradedItemCase expired = DegradedItemCase.builder().id(UUID.randomUUID())
                .choice(DegradedItemChoice.PARTIAL_WITH_ITEM_BACK)
                .paidAmount(new BigDecimal("90000.00"))
                .decidedAt(Instant.parse("2026-11-24T00:00:00Z"))
                .pickupDeadline(pickupDeadline)
                .pickupExpiredAt(Instant.parse("2026-12-01T00:05:00Z"))
                .build();

        MyProductResponse res = new ProductMapper().toMyProduct(p, null, null, null, null, expired);

        assertEquals(com.rehome.rehome.entity.enums.UnclaimedReason.DEGRADED_NOT_PICKED_UP, res.getUnclaimedReason());
        assertEquals("PARTIAL_WITH_ITEM_BACK", res.getDegradedCase().decision());
        assertEquals(0, new BigDecimal("90000").compareTo(res.getDegradedCase().paidAmount()));
        assertEquals(pickupDeadline, res.getDegradedCase().pickupDeadline());
    }

    // ==================== getInventory (Moderator Dashboard: lọc tồn kho theo kho) ====================

    private static final UUID INVENTORY_WAREHOUSE_ID = UUID.randomUUID();

    private Account moderatorOf(Warehouse warehouse) {
        return Account.builder()
                .id(UUID.randomUUID())
                .role(Role.MODERATOR)
                .warehouse(warehouse)
                .build();
    }

    private Account inventoryModerator() {
        return moderatorOf(Warehouse.builder().id(INVENTORY_WAREHOUSE_ID).code("Q7").build());
    }

    private Product inventoryProduct(String id, String name, ProductStatus status,
                                     String agreedPrice, Integer termLengthDays) {
        ConsignmentReceipt receipt = ConsignmentReceipt.builder()
                .agreedPrice(new BigDecimal(agreedPrice))
                .termLengthDays(termLengthDays)
                .build();
        return Product.builder()
                .id(id)
                .name(name)
                .status(status)
                .consignmentReceipt(receipt)
                .build();
    }

    private void stubInventory(Page<Product> page) {
        when(productRepository.findInventory(any(), any(), anyBoolean(), any(Pageable.class))).thenReturn(page);
    }

    private Pageable captureInventoryPageable() {
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(productRepository).findInventory(any(), any(), anyBoolean(), captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("getInventory: map đúng id, tên, trạng thái, giá thỏa thuận và số ngày mỗi kỳ")
    void getInventory_mapsAllFields() {
        Product p = inventoryProduct("Q7-AK-000845", "Áo sơ mi Zara trắng",
                ProductStatus.ON_SALE, "450000.00", 30);
        stubInventory(new PageImpl<>(List.of(p)));

        PageResponse<InventoryItemResponse> res =
                service.getInventory(inventoryModerator(), ProductStatus.ON_SALE, false, 0, 20);

        assertEquals(1, res.getContent().size());
        InventoryItemResponse item = res.getContent().get(0);
        assertEquals("Q7-AK-000845", item.getId());
        assertEquals("Áo sơ mi Zara trắng", item.getName());
        assertEquals(ProductStatus.ON_SALE, item.getStatus());
        assertEquals(0, new BigDecimal("450000.00").compareTo(item.getAgreedPrice()));
        assertEquals(30, item.getTermLengthDays());
    }

    @Test
    @DisplayName("getInventory: giữ nguyên thứ tự và map đủ nhiều món")
    void getInventory_multipleItems_keepsOrder() {
        Product p1 = inventoryProduct("Q7-AK-000846", "Áo B", ProductStatus.PLATFORM_OWNED, "100000", 30);
        Product p2 = inventoryProduct("Q7-AK-000845", "Áo A", ProductStatus.ON_SALE, "200000", 60);
        stubInventory(new PageImpl<>(List.of(p1, p2)));

        PageResponse<InventoryItemResponse> res =
                service.getInventory(inventoryModerator(), null, false, 0, 20);

        assertThat(res.getContent()).extracting(InventoryItemResponse::getId)
                .containsExactly("Q7-AK-000846", "Q7-AK-000845");
        assertThat(res.getContent()).extracting(InventoryItemResponse::getTermLengthDays)
                .containsExactly(30, 60);
    }

    @Test
    @DisplayName("getInventory: luôn giới hạn theo kho của Moderator đang đăng nhập")
    void getInventory_scopedToModeratorWarehouse() {
        stubInventory(Page.empty());

        service.getInventory(inventoryModerator(), null, false, 0, 20);

        verify(productRepository).findInventory(
                eq(INVENTORY_WAREHOUSE_ID), isNull(), eq(false), any(Pageable.class));
    }

    @Test
    @DisplayName("getInventory: hai Moderator khác kho -> mỗi người chỉ truy vấn đúng kho của mình")
    void getInventory_differentModerators_differentWarehouses() {
        UUID warehouseA = UUID.randomUUID();
        UUID warehouseB = UUID.randomUUID();
        stubInventory(Page.empty());

        service.getInventory(moderatorOf(Warehouse.builder().id(warehouseA).build()), null, false, 0, 20);
        service.getInventory(moderatorOf(Warehouse.builder().id(warehouseB).build()), null, false, 0, 20);

        verify(productRepository).findInventory(eq(warehouseA), any(), anyBoolean(), any(Pageable.class));
        verify(productRepository).findInventory(eq(warehouseB), any(), anyBoolean(), any(Pageable.class));
    }

    @Test
    @DisplayName("getInventory: Moderator chưa gán kho -> MODERATOR_NO_WAREHOUSE, không đụng DB")
    void getInventory_noWarehouse_throws() {
        AppException ex = assertThrows(AppException.class,
                () -> service.getInventory(moderatorOf(null), null, false, 0, 20));

        assertEquals(ErrorCode.MODERATOR_NO_WAREHOUSE, ex.getErrorCode());
        verifyNoInteractions(productRepository);
    }

    @Test
    @DisplayName("getInventory: lọc PLATFORM_OWNED -> truyền đúng status xuống repository")
    void getInventory_platformOwnedStatus_passedToRepository() {
        stubInventory(Page.empty());

        service.getInventory(inventoryModerator(), ProductStatus.PLATFORM_OWNED, false, 0, 20);

        verify(productRepository).findInventory(
                eq(INVENTORY_WAREHOUSE_ID), eq(ProductStatus.PLATFORM_OWNED), eq(false), any(Pageable.class));
    }

    @Test
    @DisplayName("getInventory: degradedOnly = true (status DEGRADED) -> truyền cờ xuống repository")
    void getInventory_degradedOnly_passedToRepository() {
        stubInventory(Page.empty());

        service.getInventory(inventoryModerator(), null, true, 0, 20);

        verify(productRepository).findInventory(
                eq(INVENTORY_WAREHOUSE_ID), isNull(), eq(true), any(Pageable.class));
    }

    @Test
    @DisplayName("getInventory: không gửi status -> truyền null (lấy tất cả trạng thái trong kho)")
    void getInventory_nullStatus_passesNull() {
        stubInventory(Page.empty());

        service.getInventory(inventoryModerator(), null, false, 0, 20);

        verify(productRepository).findInventory(
                eq(INVENTORY_WAREHOUSE_ID), isNull(), eq(false), any(Pageable.class));
    }

    @Test
    @DisplayName("getInventory: page âm -> về 0")
    void getInventory_negativePage_clampedToZero() {
        stubInventory(Page.empty());

        service.getInventory(inventoryModerator(), null, false, -5, 20);

        assertEquals(0, captureInventoryPageable().getPageNumber());
    }

    @Test
    @DisplayName("getInventory: size < 1 -> mặc định 20")
    void getInventory_sizeBelowOne_usesDefault() {
        stubInventory(Page.empty());

        service.getInventory(inventoryModerator(), null, false, 0, 0);

        assertEquals(20, captureInventoryPageable().getPageSize());
    }

    @Test
    @DisplayName("getInventory: size vượt trần -> bị chặn ở 50")
    void getInventory_sizeAboveMax_cappedAtFifty() {
        stubInventory(Page.empty());

        service.getInventory(inventoryModerator(), null, false, 2, 1000);

        Pageable pageable = captureInventoryPageable();
        assertEquals(2, pageable.getPageNumber());
        assertEquals(50, pageable.getPageSize());
    }

    @Test
    @DisplayName("getInventory: size hợp lệ được giữ nguyên")
    void getInventory_validSize_kept() {
        stubInventory(Page.empty());

        service.getInventory(inventoryModerator(), null, false, 3, 35);

        Pageable pageable = captureInventoryPageable();
        assertEquals(3, pageable.getPageNumber());
        assertEquals(35, pageable.getPageSize());
    }

    @Test
    @DisplayName("getInventory: sắp xếp theo createdAt giảm dần")
    void getInventory_sortedByCreatedAtDesc() {
        stubInventory(Page.empty());

        service.getInventory(inventoryModerator(), null, false, 0, 20);

        assertEquals(Sort.by(Sort.Direction.DESC, "createdAt"), captureInventoryPageable().getSort());
    }

    @Test
    @DisplayName("getInventory: kho trống -> trả danh sách rỗng, tổng bằng 0")
    void getInventory_emptyWarehouse_returnsEmptyPage() {
        stubInventory(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        PageResponse<InventoryItemResponse> res =
                service.getInventory(inventoryModerator(), null, false, 0, 20);

        assertTrue(res.getContent().isEmpty());
        assertEquals(0, res.getTotalElements());
        assertEquals(0, res.getTotalPages());
    }

    @Test
    @DisplayName("getInventory: giữ nguyên thông tin phân trang từ repository")
    void getInventory_keepsPagingInfo() {
        Pageable page1 = PageRequest.of(1, 2);
        Product p = inventoryProduct("Q7-AK-000846", "Áo B", ProductStatus.ON_SALE, "100000", 30);
        stubInventory(new PageImpl<>(List.of(p), page1, 5));

        PageResponse<InventoryItemResponse> res =
                service.getInventory(inventoryModerator(), null, false, 1, 2);

        assertEquals(1, res.getPage());
        assertEquals(2, res.getSize());
        assertEquals(5, res.getTotalElements());
        assertEquals(3, res.getTotalPages());
    }


    // =====================================================================
    // donate() - POST /products/{id}/donate
    // =====================================================================

    private final DonateProductRequest donationRequest = new DonateProductRequest(UUID.randomUUID(), true);

    private void stubReceivingCampaign() {
        Campaign campaign = Campaign.builder()
                .id(donationRequest.campaignId())
                .title("Campaign")
                .status(CampaignStatus.OPEN)
                .endTime(Instant.now().plusSeconds(3600))
                .warehouses(java.util.Set.of(product.getWarehouse()))
                .organization(OrganizationProfile.builder().displayName("Organization").build())
                .build();
        when(campaignRepository.findByIdForUpdate(donationRequest.campaignId())).thenReturn(Optional.of(campaign));
    }

    private void stubDonationSaveAssignsId() {
        when(donationRepository.save(any())).thenAnswer(invocation -> {
            com.rehome.rehome.entity.marketplace.Donation d = invocation.getArgument(0);
            d.setId(UUID.randomUUID());
            d.setCreatedAt(Instant.now());
            return d;
        });
    }

    @Test
    @DisplayName("donate: ON_SALE -> DONATED, tạo donation PENDING_PICKUP, enqueue DONATION_PICKUP")
    void donate_onSale_marksDonatedAndCreatesDonation() {
        Warehouse warehouse = Warehouse.builder().id(UUID.randomUUID()).name("Kho Q7").build();
        product.setWarehouse(warehouse);
        stubFindProduct();
        stubDonationSaveAssignsId();
        stubReceivingCampaign();

        DonateProductResponse res = service.donate(owner, PRODUCT_ID, donationRequest);

        assertEquals(ProductStatus.DONATED, product.getStatus());
        verify(productRepository).save(product);
        verify(donationRepository).save(any());
        verify(queueService).enqueue(eq(com.rehome.rehome.entity.enums.QueueType.DONATION_PREP),
                anyString(), eq(warehouse));
        verify(endOfTermDecisionRepository, never()).findFirstByProduct_IdAndDecisionIsNullOrderByDeadlineDesc(any());
        verify(itemWithdrawalRequestRepository, never()).save(any());
        assertEquals(PRODUCT_ID, res.productId());
        assertEquals(ProductStatus.DONATED, res.productStatus());
        assertEquals(donationRequest.campaignId(), res.campaignId());
        verify(donationRepository).save(argThat(donation -> Boolean.TRUE.equals(donation.getIsAnonymous())
                && donation.getDonorName() == null
                && donationRequest.campaignId().equals(donation.getCampaign().getId())
                && donation.getStatus() == DonationStatus.PENDING_PICKUP));
    }

    @Test
    @DisplayName("donate: WAREHOUSE -> chốt EndOfTermDecision.decision = DONATE")
    void donate_warehouse_finalizesEndOfTermDecisionAsDonate() {
        product.setStatus(ProductStatus.WAREHOUSE);
        product.setWarehouse(Warehouse.builder().id(UUID.randomUUID()).build());
        stubFindProduct();
        stubDonationSaveAssignsId();
        stubReceivingCampaign();

        EndOfTermDecision decision = EndOfTermDecision.builder().id(UUID.randomUUID()).product(product).build();
        when(endOfTermDecisionRepository.findByProductIds(List.of(PRODUCT_ID)))
                .thenReturn(List.of(decision));

        service.donate(owner, PRODUCT_ID, donationRequest);

        assertEquals(com.rehome.rehome.entity.enums.EndOfTermChoice.DONATE, decision.getDecision());
        assertNotNull(decision.getDecidedAt());
        verify(endOfTermDecisionRepository).save(decision);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value = ProductStatus.class, names = {"WAREHOUSE", "WITHDRAWN"})
    @DisplayName("donate: PENDING_PICKUP -> CONVERTED_TO_DONATION, hoàn phí và dequeue WITHDRAWAL")
    void donate_pendingPickup_convertsWithdrawalAndDequeues(ProductStatus previousStatus) {
        Warehouse warehouse = Warehouse.builder().id(UUID.randomUUID()).build();
        product.setStatus(previousStatus);
        product.setWarehouse(warehouse);
        stubFindProduct();
        stubDonationSaveAssignsId();
        stubReceivingCampaign();

        ItemWithdrawalRequest withdrawal = ItemWithdrawalRequest.builder()
                .id(UUID.randomUUID())
                .status(ItemWithdrawalStatus.PENDING_PICKUP)
                .build();
        when(itemWithdrawalRequestRepository.findFirstByProduct_IdAndStatusIn(eq(PRODUCT_ID), any()))
                .thenReturn(Optional.of(withdrawal));

        service.donate(owner, PRODUCT_ID, donationRequest);

        assertEquals(ItemWithdrawalStatus.CONVERTED_TO_DONATION, withdrawal.getStatus());
        verify(itemWithdrawalRequestRepository).saveAndFlush(withdrawal);
        verify(itemWithdrawalRequestService).refundDonationFee(withdrawal);
        verify(queueService).dequeue(com.rehome.rehome.entity.enums.QueueType.WITHDRAWAL,
                withdrawal.getId().toString());
        assertEquals(ProductStatus.DONATED, product.getStatus());
        verify(endOfTermDecisionRepository, never()).findByProductIds(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value = ProductStatus.class, names = {"WAREHOUSE", "WITHDRAWN"})
    @DisplayName("donate: PENDING_APPROVAL -> 409, không đổi gì")
    void donate_pendingApproval_throwsConflict(ProductStatus previousStatus) {
        product.setStatus(previousStatus);
        product.setWarehouse(Warehouse.builder().id(UUID.randomUUID()).build());
        stubFindProduct();

        ItemWithdrawalRequest withdrawal = ItemWithdrawalRequest.builder()
                .id(UUID.randomUUID())
                .status(ItemWithdrawalStatus.PENDING_APPROVAL)
                .build();
        when(itemWithdrawalRequestRepository.findFirstByProduct_IdAndStatusIn(eq(PRODUCT_ID), any()))
                .thenReturn(Optional.of(withdrawal));

        assertError(ErrorCode.WITHDRAWAL_PENDING_APPROVAL, () -> service.donate(owner, PRODUCT_ID, donationRequest));
        verify(donationRepository, never()).save(any());
        assertEquals(previousStatus, product.getStatus());
        verify(itemWithdrawalRequestService, never()).refundDonationFee(any());
    }

    @Test
    @DisplayName("donate: trạng thái không hợp lệ (SOLD) -> 409")
    void donate_invalidStatus_throwsConflict() {
        product.setStatus(ProductStatus.SOLD);
        stubFindProduct();

        assertError(ErrorCode.PRODUCT_NOT_DONATABLE, () -> service.donate(owner, PRODUCT_ID, donationRequest));
        verify(donationRepository, never()).save(any());
    }

    @Test
    @DisplayName("donate: không phải chủ sản phẩm -> 403")
    void donate_notOwner_throwsForbidden() {
        stubFindProduct();
        Account stranger = Account.builder().id(UUID.randomUUID()).role(Role.MEMBER).build();

        assertError(ErrorCode.PRODUCT_FORBIDDEN, () -> service.donate(stranger, PRODUCT_ID, donationRequest));
        verify(donationRepository, never()).save(any());
    }
    @Test
    void donate_takeBackBeforeHandover_replacesDecision() {
        product.setStatus(ProductStatus.WITHDRAWN);
        product.setWarehouse(Warehouse.builder().id(UUID.randomUUID()).build());
        stubFindProduct();
        stubDonationSaveAssignsId();
        stubReceivingCampaign();
        EndOfTermDecision decision = EndOfTermDecision.builder()
                .product(product).decision(EndOfTermChoice.TAKE_BACK).decidedAt(Instant.now()).build();
        when(endOfTermDecisionRepository.findByProductIds(List.of(PRODUCT_ID))).thenReturn(List.of(decision));

        service.donate(owner, PRODUCT_ID, donationRequest);

        assertEquals(EndOfTermChoice.DONATE, decision.getDecision());
        assertNull(decision.getTakenBackAt());
        verify(auditLogger).log(eq(owner), eq("DONATE_CONSIGNED_ITEM"), eq("PRODUCT"), eq(PRODUCT_ID),
                argThat(detail -> detail.get("caseType").asText().equals("C2")));
    }

    @Test
    void donate_degradedPickupBeforeHandover_keepsCompensation() {
        product.setStatus(ProductStatus.WITHDRAWN);
        product.setWarehouse(Warehouse.builder().id(UUID.randomUUID()).build());
        stubFindProduct();
        stubDonationSaveAssignsId();
        stubReceivingCampaign();
        BigDecimal compensation = new BigDecimal("50000");
        DegradedItemCase degraded = DegradedItemCase.builder().product(product)
                .choice(DegradedItemChoice.PARTIAL_WITH_ITEM_BACK).paidAmount(compensation)
                .decidedAt(Instant.now()).build();
        when(degradedItemCaseRepository.findFirstByProduct_IdOrderByCreatedAtDesc(PRODUCT_ID))
                .thenReturn(Optional.of(degraded));

        service.donate(owner, PRODUCT_ID, donationRequest);

        assertTrue(degraded.isItemDonated());
        assertNull(degraded.getPickedUpAt());
        assertEquals(compensation, degraded.getPaidAmount());
        verify(auditLogger).log(eq(owner), eq("DONATE_CONSIGNED_ITEM"), eq("PRODUCT"), eq(PRODUCT_ID),
                argThat(detail -> detail.get("caseType").asText().equals("C3")));
    }

    @Test
    void donate_warehouseWithoutEndOfTermDecision_rejectsProduct() {
        product.setStatus(ProductStatus.WAREHOUSE);
        stubFindProduct();

        assertError(ErrorCode.PRODUCT_NOT_DONATABLE, () -> service.donate(owner, PRODUCT_ID, donationRequest));
        verify(donationRepository, never()).save(any());
    }

}
