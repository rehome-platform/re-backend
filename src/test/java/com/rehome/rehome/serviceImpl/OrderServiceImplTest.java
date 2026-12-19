package com.rehome.rehome.serviceImpl;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.verifyNoInteractions;

import com.rehome.rehome.client.GhnApi;
import com.rehome.rehome.client.GhnShippingFeeCalculator;
import com.rehome.rehome.dto.request.CreateOrderRequest;
import com.rehome.rehome.dto.request.PackScanRequest;
import com.rehome.rehome.dto.request.PayOrdersRequest;
import com.rehome.rehome.dto.request.RateOrderRequest;
import com.rehome.rehome.dto.response.OrderCancelResponse;
import com.rehome.rehome.dto.response.OrderConfirmReceiptResponse;
import com.rehome.rehome.dto.response.OrderDetailResponse;
import com.rehome.rehome.dto.response.OrderListResponse;
import com.rehome.rehome.dto.response.OrderRatingResponse;
import com.rehome.rehome.dto.response.OrderResponse;
import com.rehome.rehome.dto.response.OrderSummaryResponse;
import com.rehome.rehome.dto.response.OrderTrackingResponse;
import com.rehome.rehome.dto.response.PackScanResponse;
import com.rehome.rehome.dto.response.PayOrdersResponse;
import com.rehome.rehome.dto.response.SoldOrderListResponse;
import com.rehome.rehome.dto.response.SoldOrderResponse;
import com.rehome.rehome.dto.response.WarehouseOrderListResponse;
import com.rehome.rehome.dto.response.WarehouseOrderResponse;
import com.rehome.rehome.dto.response.WrongItemDetail;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.CancelReason;
import com.rehome.rehome.entity.enums.OrderPaymentMethod;
import com.rehome.rehome.entity.enums.OrderStatus;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.enums.ReturnedItemAction;
import com.rehome.rehome.entity.enums.WalletTransactionType;
import com.rehome.rehome.entity.enums.WalletType;
import com.rehome.rehome.entity.enums.QueueType;
import com.rehome.rehome.service.QueueService;
import com.rehome.rehome.entity.marketplace.Brand;
import com.rehome.rehome.entity.marketplace.Cart;
import com.rehome.rehome.entity.marketplace.CartItem;
import com.rehome.rehome.entity.marketplace.ConsignmentReceipt;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.OrderTrackingEvent;
import com.rehome.rehome.entity.marketplace.Payment;
import com.rehome.rehome.entity.marketplace.PlatformFund;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.ProductPhoto;
import com.rehome.rehome.entity.marketplace.QueueItem;
import com.rehome.rehome.entity.marketplace.ReturnRequest;
import com.rehome.rehome.entity.marketplace.ShippingAddress;
import com.rehome.rehome.entity.marketplace.Wallet;
import com.rehome.rehome.entity.marketplace.WalletTransaction;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.exception.BadRequestException;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.exception.ConflictException;
import com.rehome.rehome.dto.response.CreateShipmentResponse;
import com.rehome.rehome.exception.ForbiddenException;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.CartItemRepository;
import com.rehome.rehome.repository.CartRepository;
import com.rehome.rehome.repository.OrderItemRepository;
import com.rehome.rehome.repository.OrderRepository;
import com.rehome.rehome.repository.OrderTrackingEventRepository;
import com.rehome.rehome.repository.PaymentRepository;
import com.rehome.rehome.repository.PlatformFundRepository;
import com.rehome.rehome.repository.ProductPhotoRepository;
import com.rehome.rehome.repository.ProductRepository;
import com.rehome.rehome.repository.QueueItemRepository;
import com.rehome.rehome.repository.ReturnRequestRepository;
import com.rehome.rehome.repository.ShippingAddressRepository;
import com.rehome.rehome.repository.WalletRepository;
import com.rehome.rehome.repository.WalletTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.rehome.rehome.constant.SystemConfigKeys;
import com.rehome.rehome.service.SystemConfigReader;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
@ExtendWith(MockitoExtension.class)
class OrderServiceImplTest {
    @org.mockito.Mock private com.rehome.rehome.component.BusinessNotifications businessNotifications;


    @Mock com.rehome.rehome.service.PointsService pointsService;
    @Mock AccountRepository accountRepository;
    @Mock ShippingAddressRepository shippingAddressRepository;
    @Mock CartRepository cartRepository;
    @Mock CartItemRepository cartItemRepository;
    @Mock ProductRepository productRepository;
    @Mock OrderRepository orderRepository;
    @Mock OrderItemRepository orderItemRepository;
    @Mock OrderTrackingEventRepository orderTrackingEventRepository;
    @Mock ReturnRequestRepository returnRequestRepository;
    @Mock ProductPhotoRepository productPhotoRepository;
    @Mock PaymentRepository paymentRepository;
    @Mock WalletRepository walletRepository;
    @Mock WalletTransactionRepository walletTransactionRepository;
    @Mock PlatformFundRepository platformFundRepository;
    @Mock QueueService queueService;
    @Mock QueueItemRepository queueItemRepository;
    @Mock GhnApi ghnApi;
    @Mock GhnShippingFeeCalculator ghnShippingFeeCalculator;
    @Mock SystemConfigReader systemConfigReader;
    @Mock private com.rehome.rehome.component.AuditLogger auditLogger;
    @Mock private com.rehome.rehome.service.ContentModerationService moderation;
    @org.mockito.Spy private com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
    @InjectMocks
    OrderServiceImpl orderService;

    Account member;
    Account seller;
    String email;
    ShippingAddress address;
    Warehouse warehouse1;
    Warehouse warehouse2;
    ConsignmentReceipt receipt;
    Product product1;
    Product product2;


    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(orderService, "taxRate", BigDecimal.ZERO);
        ReflectionTestUtils.setField(orderService, "taxRate", BigDecimal.ZERO);
        ReflectionTestUtils.setField(orderService, "ghnBaseUrl", "https://dev-online-gateway.ghn.vn/shiip/public-api");
        lenient().when(systemConfigReader.getInt(eq(SystemConfigKeys.ORDER_PAYMENT_TIMEOUT_MINUTES), anyInt()))
                .thenReturn(15);
        lenient().when(systemConfigReader.getInt(eq(SystemConfigKeys.RETURN_REQUEST_WINDOW_DAYS), anyInt()))
                .thenReturn(3);
        email = "member@example.com";
        member = Account.builder().id(UUID.randomUUID()).email(email).build();

        address = ShippingAddress.builder().id(UUID.randomUUID()).member(member)
                .recipientName("Tạ Thị Ngọc Anh")
                .phone("0912345678")
                .addressDetail("12 Nguyễn Trãi, Q.1, TP.HCM")
                .build();

        warehouse1 = Warehouse.builder().id(UUID.randomUUID()).name("Kho Quận 7").build();
        warehouse2 = Warehouse.builder().id(UUID.randomUUID()).name("Kho Bình Thạnh").build();

        receipt = ConsignmentReceipt.builder()
                .commissionRateTerm1(new BigDecimal("0.10"))
                .commissionRateTerm2(new BigDecimal("0.15"))
                .commissionRateTerm3(new BigDecimal("0.20"))
                .build();

        // Product.member_id là NOT NULL, và createOrders phải so người ký gửi với người mua
        seller = Account.builder().id(UUID.randomUUID()).email("seller@example.com").build();

        product1 = Product.builder()
                .id("Q7-AK-000845")
                .status(ProductStatus.ON_SALE)
                .currentPrice(new BigDecimal("220000"))
                .currentTerm((short) 1)
                .warehouse(warehouse1)
                .consignmentReceipt(receipt)
                .member(seller)
                .build();

        product2 = Product.builder()
                .id("Q7-AK-000912")
                .status(ProductStatus.ON_SALE)
                .currentPrice(new BigDecimal("380000"))
                .currentTerm((short) 1)
                .warehouse(warehouse2)
                .consignmentReceipt(receipt)
                .member(seller)
                .build();
    }

    private void stubOrderSaveAssignsId() {
        when(orderRepository.save(any())).thenAnswer(invocation -> {
            Order saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });
    }

    @Test
    void createOrders_throwsBadRequest_whenShippingAddressIdIsBlank() {
        CreateOrderRequest request = new CreateOrderRequest("  ", List.of("Q7-AK-000845"), null);

        assertThatThrownBy(() -> orderService.createOrders(email, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("shippingAddressId là bắt buộc.");

        verify(accountRepository, never()).findByEmail(any());
    }

    @Test
    void createOrders_throwsBadRequest_whenShippingAddressIdIsNotValidUuid() {
        CreateOrderRequest request = new CreateOrderRequest("addr-001", List.of("Q7-AK-000845"), null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));

        assertThatThrownBy(() -> orderService.createOrders(email, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("shippingAddressId không hợp lệ.");

        verify(shippingAddressRepository, never()).findById(any());
    }

    @Test
    void createOrders_throwsNotFound_whenAccountDoesNotExist() {
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), List.of("Q7-AK-000845"), null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.createOrders(email, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account không tồn tại");
    }

    @Test
    void createOrders_throwsNotFound_whenShippingAddressDoesNotBelongToMember() {
        Account anotherMember = Account.builder().id(UUID.randomUUID()).email("other@example.com").build();
        ShippingAddress othersAddress = ShippingAddress.builder().id(address.getId()).member(anotherMember).build();
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), List.of("Q7-AK-000845"), null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(othersAddress));

        assertThatThrownBy(() -> orderService.createOrders(email, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy địa chỉ.");

        verify(productRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void createOrders_throwsBadRequest_whenNoProductIdsGiven_andMemberHasNoCart() {
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), List.of(), null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(address));
        when(cartRepository.findByMember_Id(member.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.createOrders(email, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Giỏ hàng trống.");
    }

    @Test
    void createOrders_throwsBadRequest_whenCartHasNoItems() {
        Cart cart = Cart.builder().id(UUID.randomUUID()).member(member).build();
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), null, null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(address));
        when(cartRepository.findByMember_Id(member.getId())).thenReturn(Optional.of(cart));
        when(cartItemRepository.findAllByCartIdWithProduct(cart.getId())).thenReturn(List.of());

        assertThatThrownBy(() -> orderService.createOrders(email, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Giỏ hàng trống.");
    }

    @Test
    void createOrders_throwsNotFound_whenBuyNowProductDoesNotExist() {
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), List.of("P-404"), null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(address));
        when(productRepository.findByIdForUpdate("P-404")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.createOrders(email, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy sản phẩm.");

        verify(orderRepository, never()).save(any());
    }

    @Test
    void createOrders_throwsConflict_whenBuyNowProductIsNotOnSale() {
        product1.setStatus(ProductStatus.RESERVED);
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), List.of("Q7-AK-000845"), null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(address));
        when(productRepository.findByIdForUpdate("Q7-AK-000845")).thenReturn(Optional.of(product1));

        assertThatThrownBy(() -> orderService.createOrders(email, request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Sản phẩm không còn để bán.");

        verify(orderRepository, never()).save(any());
    }

    // Buy-now không đi qua giỏ nên phải chặn lại ở createOrders, không chỉ ở addItem
    @Test
    void createOrders_throwsConflict_whenBuyNowProductIsOwnedByBuyer() {
        product1.setMember(member);
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), List.of("Q7-AK-000845"), null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(address));
        when(productRepository.findByIdForUpdate("Q7-AK-000845")).thenReturn(Optional.of(product1));

        assertThatThrownBy(() -> orderService.createOrders(email, request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Bạn không thể mua món do chính mình ký gửi.");

        verify(orderRepository, never()).save(any());
        verify(productRepository, never()).save(any());
    }

    @Test
    void createOrders_createsSingleOrder_forBuyNowFlow_andReservesProduct() {
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), List.of("Q7-AK-000845"), null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(address));
        when(productRepository.findByIdForUpdate("Q7-AK-000845")).thenReturn(Optional.of(product1));
        when(ghnShippingFeeCalculator.calculate(any(), any(ShippingAddress.class))).thenReturn(new BigDecimal("25000"));
        stubOrderSaveAssignsId();

        List<OrderResponse> responses = orderService.createOrders(email, request);

        assertThat(responses).hasSize(1);
        OrderResponse response = responses.get(0);
        assertThat(response.getId()).isNotNull();
        assertThat(response.getWarehouseId()).isEqualTo(warehouse1.getId().toString());
        assertThat(response.getShippingRecipientName()).isEqualTo("Tạ Thị Ngọc Anh");
        assertThat(response.getShippingPhone()).isEqualTo("0912345678");
        assertThat(response.getShippingAddressDetail()).isEqualTo("12 Nguyễn Trãi, Q.1, TP.HCM");
        assertThat(response.getSubtotal()).isEqualTo(new BigDecimal("220000"));
        assertThat(response.getShippingFee()).isEqualTo(new BigDecimal("25000"));
        assertThat(response.getTotalAmount()).isEqualTo(new BigDecimal("245000"));
        assertThat(response.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT.name());
        assertThat(response.getOrderNo()).startsWith("OD-" + Year.now(ZoneOffset.UTC).getValue() + "-");
        assertThat(response.getPaymentDeadline()).isAfter(Instant.now());

        assertThat(product1.getStatus()).isEqualTo(ProductStatus.RESERVED);
        verify(productRepository).save(product1);

        ArgumentCaptor<OrderItem> itemCaptor = ArgumentCaptor.forClass(OrderItem.class);
        verify(orderItemRepository).save(itemCaptor.capture());
        assertThat(itemCaptor.getValue().getProduct()).isEqualTo(product1);
        assertThat(itemCaptor.getValue().getPriceAtOrder()).isEqualTo(new BigDecimal("220000"));
        assertThat(itemCaptor.getValue().getCommissionRateApplied()).isEqualTo(new BigDecimal("0.10"));

        verify(cartItemRepository, never()).deleteByCart_IdAndProduct_IdIn(any(), any());
    }

    @Test
    void createOrders_buyNow_removesOrderedProductFromCart_whenAlsoPresentThere() {
        Cart cart = Cart.builder().id(UUID.randomUUID()).member(member).build();
        CartItem item1 = CartItem.builder().id(UUID.randomUUID()).cart(cart).product(product1).build();
        CartItem item2 = CartItem.builder().id(UUID.randomUUID()).cart(cart).product(product2).build();
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), List.of("Q7-AK-000845"), null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(address));
        when(productRepository.findByIdForUpdate("Q7-AK-000845")).thenReturn(Optional.of(product1));
        when(cartRepository.findByMember_Id(member.getId())).thenReturn(Optional.of(cart));
        when(cartItemRepository.findAllByCartIdWithProduct(cart.getId())).thenReturn(List.of(item1, item2));
        when(ghnShippingFeeCalculator.calculate(any(), any(ShippingAddress.class))).thenReturn(new BigDecimal("25000"));
        stubOrderSaveAssignsId();

        orderService.createOrders(email, request);

        ArgumentCaptor<List<String>> idsCaptor = ArgumentCaptor.forClass(List.class);
        verify(cartItemRepository).deleteByCart_IdAndProduct_IdIn(eq(cart.getId()), idsCaptor.capture());
        assertThat(idsCaptor.getValue()).containsExactly("Q7-AK-000845");
    }

    @Test
    void createOrders_buyNow_doesNotTouchCart_whenOrderedProductNotInCart() {
        Cart cart = Cart.builder().id(UUID.randomUUID()).member(member).build();
        CartItem item2 = CartItem.builder().id(UUID.randomUUID()).cart(cart).product(product2).build();
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), List.of("Q7-AK-000845"), null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(address));
        when(productRepository.findByIdForUpdate("Q7-AK-000845")).thenReturn(Optional.of(product1));
        when(cartRepository.findByMember_Id(member.getId())).thenReturn(Optional.of(cart));
        when(cartItemRepository.findAllByCartIdWithProduct(cart.getId())).thenReturn(List.of(item2));
        when(ghnShippingFeeCalculator.calculate(any(), any(ShippingAddress.class))).thenReturn(new BigDecimal("25000"));
        stubOrderSaveAssignsId();

        orderService.createOrders(email, request);

        verify(cartItemRepository, never()).deleteByCart_IdAndProduct_IdIn(any(), any());
    }

    @Test
    void createOrders_usesCommissionRateOfCurrentTerm() {
        product1.setCurrentTerm((short) 2);
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), List.of("Q7-AK-000845"), null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(address));
        when(productRepository.findByIdForUpdate("Q7-AK-000845")).thenReturn(Optional.of(product1));
        when(ghnShippingFeeCalculator.calculate(any(), any(ShippingAddress.class))).thenReturn(new BigDecimal("25000"));
        stubOrderSaveAssignsId();

        orderService.createOrders(email, request);

        ArgumentCaptor<OrderItem> itemCaptor = ArgumentCaptor.forClass(OrderItem.class);
        verify(orderItemRepository).save(itemCaptor.capture());
        assertThat(itemCaptor.getValue().getCommissionRateApplied()).isEqualTo(new BigDecimal("0.15"));
        assertThat(itemCaptor.getValue().getTermApplied()).isEqualTo((short) 2);
    }

    @Test
    void createOrders_splitsCartIntoOneOrderPerProduct_acrossDifferentWarehouses_andClearsOrderedCartItems() {
        Cart cart = Cart.builder().id(UUID.randomUUID()).member(member).build();
        CartItem item1 = CartItem.builder().id(UUID.randomUUID()).cart(cart).product(product1).build();
        CartItem item2 = CartItem.builder().id(UUID.randomUUID()).cart(cart).product(product2).build();
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), null, null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(address));
        when(cartRepository.findByMember_Id(member.getId())).thenReturn(Optional.of(cart));
        when(cartItemRepository.findAllByCartIdWithProduct(cart.getId())).thenReturn(List.of(item1, item2));
        when(productRepository.findByIdForUpdate("Q7-AK-000845")).thenReturn(Optional.of(product1));
        when(productRepository.findByIdForUpdate("Q7-AK-000912")).thenReturn(Optional.of(product2));
        when(ghnShippingFeeCalculator.calculate(any(), any(ShippingAddress.class))).thenReturn(new BigDecimal("25000"));
        stubOrderSaveAssignsId();

        List<OrderResponse> responses = orderService.createOrders(email, request);

        assertThat(responses).hasSize(2);
        assertThat(responses).extracting(OrderResponse::getWarehouseId)
                .containsExactlyInAnyOrder(warehouse1.getId().toString(), warehouse2.getId().toString());

        assertThat(product1.getStatus()).isEqualTo(ProductStatus.RESERVED);
        assertThat(product2.getStatus()).isEqualTo(ProductStatus.RESERVED);

        ArgumentCaptor<List<String>> idsCaptor = ArgumentCaptor.forClass(List.class);
        verify(cartItemRepository).deleteByCart_IdAndProduct_IdIn(eq(cart.getId()), idsCaptor.capture());
        assertThat(idsCaptor.getValue()).containsExactlyInAnyOrder("Q7-AK-000845", "Q7-AK-000912");
    }

    @Test
        // Giống Shopee: dù 2 món chung 1 kho vẫn phải ra 2 đơn riêng, không gộp - để trả hàng
        // được từng món độc lập.
    void createOrders_splitsCartIntoOneOrderPerProduct_evenWhenSameWarehouse() {
        product2.setWarehouse(warehouse1);
        Cart cart = Cart.builder().id(UUID.randomUUID()).member(member).build();
        CartItem item1 = CartItem.builder().id(UUID.randomUUID()).cart(cart).product(product1).build();
        CartItem item2 = CartItem.builder().id(UUID.randomUUID()).cart(cart).product(product2).build();
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), null, null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(address));
        when(cartRepository.findByMember_Id(member.getId())).thenReturn(Optional.of(cart));
        when(cartItemRepository.findAllByCartIdWithProduct(cart.getId())).thenReturn(List.of(item1, item2));
        when(productRepository.findByIdForUpdate("Q7-AK-000845")).thenReturn(Optional.of(product1));
        when(productRepository.findByIdForUpdate("Q7-AK-000912")).thenReturn(Optional.of(product2));
        when(ghnShippingFeeCalculator.calculate(any(), any(ShippingAddress.class))).thenReturn(new BigDecimal("25000"));
        stubOrderSaveAssignsId();

        List<OrderResponse> responses = orderService.createOrders(email, request);

        assertThat(responses).hasSize(2);
        assertThat(responses).extracting(OrderResponse::getWarehouseId)
                .containsExactly(warehouse1.getId().toString(), warehouse1.getId().toString());
        assertThat(responses).extracting(OrderResponse::getSubtotal)
                .containsExactlyInAnyOrder(new BigDecimal("220000"), new BigDecimal("380000"));

        verify(orderRepository, times(2)).save(any());
        verify(orderItemRepository, times(2)).save(any());
    }

    @Test
    void createOrders_throwsConflict_whenCartProductWasBoughtByAnotherMemberBeforeCheckout() {
        Cart cart = Cart.builder().id(UUID.randomUUID()).member(member).build();
        product1.setStatus(ProductStatus.SOLD);
        CartItem item1 = CartItem.builder().id(UUID.randomUUID()).cart(cart).product(product1).build();
        CreateOrderRequest request = new CreateOrderRequest(address.getId().toString(), null, null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(shippingAddressRepository.findById(address.getId())).thenReturn(Optional.of(address));
        when(cartRepository.findByMember_Id(member.getId())).thenReturn(Optional.of(cart));
        when(cartItemRepository.findAllByCartIdWithProduct(cart.getId())).thenReturn(List.of(item1));
        when(productRepository.findByIdForUpdate("Q7-AK-000845")).thenReturn(Optional.of(product1));

        assertThatThrownBy(() -> orderService.createOrders(email, request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Sản phẩm không còn để bán.");

        verify(orderRepository, never()).save(any());
        verify(cartItemRepository, never()).deleteByCart_IdAndProduct_IdIn(any(), any());
    }

    private ProductPhoto photo(Product product, String url) {
        return ProductPhoto.builder().id(UUID.randomUUID()).product(product).imageUrl(url).build();
    }

    @Test
    void getOrders_throwsNotFound_whenAccountDoesNotExist() {
        when(accountRepository.findByEmail(email)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getOrders(email, null, 0, 20))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account không tồn tại");
    }

    @Test
    void getOrders_throwsBadRequest_whenStatusValueIsInvalid() {
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));

        assertThatThrownBy(() -> orderService.getOrders(email, "PAID,NOT_A_STATUS", 0, 20))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("status không hợp lệ: NOT_A_STATUS");

        verify(orderRepository, never()).findByBuyer_IdAndStatusIn(any(), any(), any());
    }

    @Test
    void getOrders_parsesCommaSeparatedStatuses_caseInsensitively() {
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findByBuyer_IdAndStatusIn(eq(member.getId()), any(), any(Pageable.class)))
                .thenReturn(Page.empty());
        when(orderRepository.countGroupedByStatusForBuyer(member.getId())).thenReturn(List.of());

        orderService.getOrders(email, "paid, packing", 0, 20);

        ArgumentCaptor<List<OrderStatus>> statusesCaptor = ArgumentCaptor.forClass(List.class);
        verify(orderRepository).findByBuyer_IdAndStatusIn(
                eq(member.getId()), statusesCaptor.capture(), any(Pageable.class));
        assertThat(statusesCaptor.getValue()).containsExactly(OrderStatus.PAID, OrderStatus.PACKING);
    }

    @Test
    void getOrders_defaultsToAllStatuses_whenStatusIsBlank() {
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findByBuyer_IdAndStatusIn(eq(member.getId()), any(), any(Pageable.class)))
                .thenReturn(Page.empty());
        when(orderRepository.countGroupedByStatusForBuyer(member.getId())).thenReturn(List.of());

        orderService.getOrders(email, "  ", 0, 20);

        ArgumentCaptor<List<OrderStatus>> statusesCaptor = ArgumentCaptor.forClass(List.class);
        verify(orderRepository).findByBuyer_IdAndStatusIn(
                eq(member.getId()), statusesCaptor.capture(), any(Pageable.class));
        assertThat(statusesCaptor.getValue()).containsExactlyInAnyOrder(OrderStatus.values());
    }

    @Test
    void getOrders_mapsSummaryFields_withFirstItemThumbnailAndFullStatusCounts() {
        UUID orderId1 = UUID.randomUUID();
        UUID orderId2 = UUID.randomUUID();
        product1.setName("Áo A");
        product2.setName("Áo B");
        Instant paymentDeadline = Instant.parse("2026-01-10T00:00:00Z");
        Instant deliveredAt = Instant.parse("2026-01-12T00:00:00Z");
        Instant autoCompleteDeadline = Instant.parse("2026-01-15T00:00:00Z");

        Order order1 = Order.builder()
                .id(orderId1)
                .orderNo("OD-2026-000001")
                .buyer(member)
                .warehouse(warehouse1)
                .status(OrderStatus.SHIPPING)
                .totalAmount(new BigDecimal("245000"))
                .paymentDeadline(paymentDeadline)
                .deliveredAt(deliveredAt)
                .autoCompleteDeadline(autoCompleteDeadline)
                .serviceRating((short) 5)
                .build();

        Order order2 = Order.builder()
                .id(orderId2)
                .orderNo("OD-2026-000002")
                .buyer(member)
                .warehouse(warehouse2)
                .status(OrderStatus.PACKING)
                .totalAmount(new BigDecimal("380000"))
                .paymentDeadline(paymentDeadline)
                .build();

        OrderItem item1a = OrderItem.builder().id(UUID.randomUUID()).order(order1).product(product1).build();
        OrderItem item1b = OrderItem.builder().id(UUID.randomUUID()).order(order1).product(product2).build();
        OrderItem item2a = OrderItem.builder().id(UUID.randomUUID()).order(order2).product(product2).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findByBuyer_IdAndStatusIn(eq(member.getId()), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(order1, order2)));
        when(orderItemRepository.findAllByOrder_IdInOrderByIdAsc(List.of(orderId1, orderId2)))
                .thenReturn(List.of(item1a, item1b, item2a));
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any()))
                .thenReturn(List.of(photo(product1, "ao-a.jpg"), photo(product2, "ao-b.jpg")));
        when(orderRepository.countGroupedByStatusForBuyer(member.getId()))
                .thenReturn(List.of(
                        new Object[]{OrderStatus.SHIPPING, 1L},
                        new Object[]{OrderStatus.PACKING, 1L}));

        OrderListResponse result = orderService.getOrders(email, null, 0, 20);

        assertThat(result.getOrders().getContent()).hasSize(2);

        OrderSummaryResponse summary1 = result.getOrders().getContent().get(0);
        assertThat(summary1.getId()).isEqualTo(orderId1.toString());
        assertThat(summary1.getOrderNo()).isEqualTo("OD-2026-000001");
        assertThat(summary1.getStatus()).isEqualTo("SHIPPING");
        assertThat(summary1.getTotalAmount()).isEqualTo(new BigDecimal("245000"));
        assertThat(summary1.getWarehouseName()).isEqualTo("Kho Quận 7");
        assertThat(summary1.getItemCount()).isEqualTo(2);
        assertThat(summary1.getFirstItemName()).isEqualTo("Áo A");
        assertThat(summary1.getFirstItemThumbnail()).isEqualTo("ao-a.jpg");
        assertThat(summary1.getPaymentDeadline()).isEqualTo(paymentDeadline);
        assertThat(summary1.getDeliveredAt()).isEqualTo(deliveredAt);
        assertThat(summary1.getAutoCompleteDeadline()).isEqualTo(autoCompleteDeadline);
        assertThat(summary1.getServiceRating()).isEqualTo((short) 5);

        OrderSummaryResponse summary2 = result.getOrders().getContent().get(1);
        assertThat(summary2.getId()).isEqualTo(orderId2.toString());
        assertThat(summary2.getItemCount()).isEqualTo(1);
        assertThat(summary2.getFirstItemName()).isEqualTo("Áo B");
        assertThat(summary2.getFirstItemThumbnail()).isEqualTo("ao-b.jpg");
        assertThat(summary2.getDeliveredAt()).isNull();
        assertThat(summary2.getServiceRating()).isNull();

        assertThat(result.getStatusCounts())
                .containsEntry("SHIPPING", 1L)
                .containsEntry("PACKING", 1L)
                .containsEntry("PENDING_PAYMENT", 0L)
                .containsEntry("PAID", 0L)
                .containsEntry("DELIVERED", 0L)
                .containsEntry("COMPLETED", 0L)
                .containsEntry("CANCELLED", 0L);
    }

    @Test
    void getOrderDetail_throwsNotFound_whenAccountDoesNotExist() {
        UUID orderId = UUID.randomUUID();
        when(accountRepository.findByEmail(email)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getOrderDetail(email, orderId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account không tồn tại");

        verify(orderRepository, never()).findById(any());
    }

    @Test
    void getOrderDetail_throwsNotFound_whenOrderDoesNotExist() {
        UUID orderId = UUID.randomUUID();
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getOrderDetail(email, orderId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy đơn hàng.");
    }

    @Test
    void getOrderDetail_throwsForbidden_whenOrderBelongsToAnotherBuyer() {
        UUID orderId = UUID.randomUUID();
        Account anotherMember = Account.builder().id(UUID.randomUUID()).email("other@example.com").build();
        Order order = Order.builder().id(orderId).buyer(anotherMember).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.getOrderDetail(email, orderId))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Bạn không có quyền xem đơn này.");

        verify(orderItemRepository, never()).findAllByOrder_IdWithProductOrderByIdAsc(any());
    }

    @Test
    void getOrderDetail_moderator_throwsForbidden_whenHasNoWarehouse() {
        UUID orderId = UUID.randomUUID();
        Account moderator = Account.builder().id(UUID.randomUUID()).role(Role.MODERATOR).warehouse(null).build();
        Order order = Order.builder().id(orderId).buyer(member).warehouse(warehouse1).build();

        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.getOrderDetail("mod@example.com", orderId))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Bạn không có quyền xem đơn này.");
    }

    @Test
    void getOrderDetail_moderator_throwsForbidden_whenOrderBelongsToAnotherWarehouse() {
        UUID orderId = UUID.randomUUID();
        Account moderator = Account.builder().id(UUID.randomUUID()).role(Role.MODERATOR).warehouse(warehouse2).build();
        Order order = Order.builder().id(orderId).buyer(member).warehouse(warehouse1).build();

        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.getOrderDetail("mod@example.com", orderId))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Bạn không có quyền xem đơn này.");
    }

    @Test
    void getOrderDetail_moderator_allowed_whenSameWarehouse() {
        UUID orderId = UUID.randomUUID();
        Account moderator = Account.builder().id(UUID.randomUUID()).role(Role.MODERATOR).warehouse(warehouse1).build();
        Order order = Order.builder().id(orderId).buyer(member).warehouse(warehouse1)
                .paymentMethod(OrderPaymentMethod.WALLET).build();

        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of());
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any())).thenReturn(List.of());
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.empty());

        OrderDetailResponse result = orderService.getOrderDetail("mod@example.com", orderId);

        assertThat(result.getId()).isEqualTo(orderId.toString());
    }

    @Test
    void getOrderDetail_admin_allowed_regardlessOfWarehouse() {
        UUID orderId = UUID.randomUUID();
        Account admin = Account.builder().id(UUID.randomUUID()).role(Role.ADMIN).build();
        Order order = Order.builder().id(orderId).buyer(member).warehouse(warehouse1)
                .paymentMethod(OrderPaymentMethod.WALLET).build();

        when(accountRepository.findByEmail("admin@example.com")).thenReturn(Optional.of(admin));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of());
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any())).thenReturn(List.of());
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.empty());

        OrderDetailResponse result = orderService.getOrderDetail("admin@example.com", orderId);

        assertThat(result.getId()).isEqualTo(orderId.toString());
    }

    // B54: order.getRatingImageUrls() là PersistentBag lazy. Trả nguyên nó ra DTO thì Jackson đọc sau khi
    // transaction đã đóng (open-in-view tắt) → LazyInitializationException với mọi đơn. Phải copy trong service.
    @Test
    void getOrderDetail_copiesLazyImageCollections_insteadOfReturningEntityLists() {
        UUID orderId = UUID.randomUUID();
        List<String> ratingImages = new ArrayList<>(List.of("rating-1.jpg", "rating-2.jpg"));
        List<String> packingPhotos = new ArrayList<>(List.of("packing-1.jpg"));
        Order order = Order.builder().id(orderId).buyer(member).warehouse(warehouse1)
                .paymentMethod(OrderPaymentMethod.WALLET)
                .ratingImageUrls(ratingImages)
                .packingPhotoUrls(packingPhotos)
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of());
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any())).thenReturn(List.of());
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.empty());

        OrderDetailResponse result = orderService.getOrderDetail(email, orderId);

        assertThat(result.getRatingImageUrls()).containsExactly("rating-1.jpg", "rating-2.jpg")
                .isNotSameAs(ratingImages);
        assertThat(result.getPackingPhotoUrls()).containsExactly("packing-1.jpg")
                .isNotSameAs(packingPhotos);
    }

    @Test
    void getOrderDetail_mapsAllFields_withItemsAndPaidAt() {
        UUID orderId = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");
        Instant paymentDeadline = Instant.parse("2026-01-01T00:15:00Z");
        Instant deliveredAt = Instant.parse("2026-01-05T00:00:00Z");
        Instant autoCompleteDeadline = Instant.parse("2026-01-08T00:00:00Z");
        Instant ratedAt = Instant.parse("2026-01-09T00:00:00Z");
        Instant paidAt = Instant.parse("2026-01-01T00:05:00Z");

        product1.setName("Áo A");
        product1.setBrand(Brand.builder().id(UUID.randomUUID()).name("Nike").build());
        product2.setName("Áo B");
        product2.setBrand(Brand.builder().id(UUID.randomUUID()).name("Adidas").build());

        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000001")
                .buyer(member)
                .warehouse(warehouse1)
                .status(OrderStatus.DELIVERED)
                .createdAt(createdAt)
                .paymentMethod(OrderPaymentMethod.VNPAY)
                .subtotal(new BigDecimal("600000"))
                .shippingFee(new BigDecimal("25000"))
                .totalAmount(new BigDecimal("625000"))
                .paymentDeadline(paymentDeadline)
                .shippingRecipientName("Tạ Thị Ngọc Anh")
                .shippingPhone("0912345678")
                .shippingAddressDetail("12 Nguyễn Trãi, Q.1, TP.HCM")
                .ghnTrackingCode("GHN123456789")
                .deliveredAt(deliveredAt)
                .autoCompleteDeadline(autoCompleteDeadline)
                .serviceRating((short) 5)
                .ratedAt(ratedAt)
                .buyerNote("Giao giờ hành chính")
                .scannedCount(1)
                .build();

        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order)
                .product(product1).priceAtOrder(new BigDecimal("220000")).scanned(true).build();
        OrderItem item2 = OrderItem.builder().id(UUID.randomUUID()).order(order)
                .product(product2).priceAtOrder(new BigDecimal("380000")).scanned(false).build();

        Payment payment = Payment.builder().id(UUID.randomUUID()).order(order)
                .amount(new BigDecimal("625000")).paidAt(paidAt).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId))
                .thenReturn(List.of(item1, item2));
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any()))
                .thenReturn(List.of(photo(product1, "ao-a.jpg"), photo(product2, "ao-b.jpg")));
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.of(payment));

        OrderDetailResponse result = orderService.getOrderDetail(email, orderId);

        assertThat(result.getId()).isEqualTo(orderId.toString());
        assertThat(result.getOrderNo()).isEqualTo("OD-2026-000001");
        assertThat(result.getStatus()).isEqualTo("DELIVERED");
        assertThat(result.getCreatedAt()).isEqualTo(createdAt);
        assertThat(result.getPaymentMethod()).isEqualTo("VNPAY");
        assertThat(result.getPaidAt()).isEqualTo(paidAt);
        assertThat(result.getSubtotal()).isEqualTo(new BigDecimal("600000"));
        assertThat(result.getShippingFee()).isEqualTo(new BigDecimal("25000"));
        assertThat(result.getTotalAmount()).isEqualTo(new BigDecimal("625000"));
        assertThat(result.getWarehouseName()).isEqualTo("Kho Quận 7");
        assertThat(result.getShippingRecipientName()).isEqualTo("Tạ Thị Ngọc Anh");
        assertThat(result.getShippingPhone()).isEqualTo("0912345678");
        assertThat(result.getShippingAddressDetail()).isEqualTo("12 Nguyễn Trãi, Q.1, TP.HCM");
        assertThat(result.getGhnTrackingCode()).isEqualTo("GHN123456789");
        assertThat(result.getDeliveredAt()).isEqualTo(deliveredAt);
        assertThat(result.getAutoCompleteDeadline()).isEqualTo(autoCompleteDeadline);
        assertThat(result.getServiceRating()).isEqualTo((short) 5);
        assertThat(result.getRatedAt()).isEqualTo(ratedAt);
        assertThat(result.getCancelReason()).isNull();
        assertThat(result.getCancelledAt()).isNull();
        assertThat(result.getRefundAmount()).isNull();

        assertThat(result.getItems()).hasSize(2);
        assertThat(result.getItems().get(0).getProductId()).isEqualTo(product1.getId());
        assertThat(result.getItems().get(0).getName()).isEqualTo("Áo A");
        assertThat(result.getItems().get(0).getThumbnailUrl()).isEqualTo("ao-a.jpg");
        assertThat(result.getItems().get(0).getBrandName()).isEqualTo("Nike");
        assertThat(result.getItems().get(0).getPriceAtOrder()).isEqualTo(new BigDecimal("220000"));
        assertThat(result.getItems().get(0).getScanned()).isTrue();
        assertThat(result.getItems().get(1).getBrandName()).isEqualTo("Adidas");
        assertThat(result.getItems().get(1).getScanned()).isFalse();

        assertThat(result.getBuyerNote()).isEqualTo("Giao giờ hành chính");
        assertThat(result.getScannedProductIds()).containsExactly(product1.getId());
        assertThat(result.getScannedCount()).isEqualTo(1);
        assertThat(result.getTotalCount()).isEqualTo(2);
        // DELIVERED không phải trạng thái đóng gói nên không có SCAN/CREATE_SHIPMENT
        assertThat(result.getAllowedActions()).isEmpty();
        assertThat(result.getClaimedBy()).isNull();
    }

    @Test
    void getOrderDetail_allowedActions_scan_whenPackingAndNotFullyScanned() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId).buyer(member).warehouse(warehouse1)
                .status(OrderStatus.PACKING)
                .paymentMethod(OrderPaymentMethod.WALLET)
                .scannedCount(1)
                .build();
        product1.setBrand(Brand.builder().id(UUID.randomUUID()).name("Nike").build());
        product2.setBrand(Brand.builder().id(UUID.randomUUID()).name("Adidas").build());
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order)
                .product(product1).priceAtOrder(BigDecimal.ZERO).scanned(true).build();
        OrderItem item2 = OrderItem.builder().id(UUID.randomUUID()).order(order)
                .product(product2).priceAtOrder(BigDecimal.ZERO).scanned(false).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId))
                .thenReturn(List.of(item1, item2));
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any())).thenReturn(List.of());
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.empty());

        OrderDetailResponse result = orderService.getOrderDetail(email, orderId);

        assertThat(result.getAllowedActions()).containsExactly("SCAN");
    }

    @Test
    void getOrderDetail_allowedActions_createShipment_whenFullyScannedAndNoTrackingCode() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId).buyer(member).warehouse(warehouse1)
                .status(OrderStatus.PACKING)
                .paymentMethod(OrderPaymentMethod.WALLET)
                .scannedCount(1)
                .build();
        product1.setBrand(Brand.builder().id(UUID.randomUUID()).name("Nike").build());
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order)
                .product(product1).priceAtOrder(BigDecimal.ZERO).scanned(true).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId))
                .thenReturn(List.of(item1));
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any())).thenReturn(List.of());
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.empty());

        OrderDetailResponse result = orderService.getOrderDetail(email, orderId);

        assertThat(result.getAllowedActions()).containsExactly("CREATE_SHIPMENT");
    }

    @Test
    void getOrderDetail_allowedActions_empty_whenFullyScannedButAlreadyHasTrackingCode() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId).buyer(member).warehouse(warehouse1)
                .status(OrderStatus.PACKING)
                .paymentMethod(OrderPaymentMethod.WALLET)
                .scannedCount(1)
                .ghnTrackingCode("GHN123")
                .build();
        product1.setBrand(Brand.builder().id(UUID.randomUUID()).name("Nike").build());
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order)
                .product(product1).priceAtOrder(BigDecimal.ZERO).scanned(true).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId))
                .thenReturn(List.of(item1));
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any())).thenReturn(List.of());
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.empty());

        OrderDetailResponse result = orderService.getOrderDetail(email, orderId);

        assertThat(result.getAllowedActions()).isEmpty();
    }

    @Test
    void getOrderDetail_claimedBy_fromPackingQueueItem() {
        UUID orderId = UUID.randomUUID();
        Account moderator = Account.builder().id(UUID.randomUUID()).build();
        Order order = Order.builder()
                .id(orderId).buyer(member).warehouse(warehouse1)
                .status(OrderStatus.PACKING)
                .paymentMethod(OrderPaymentMethod.WALLET)
                .build();
        QueueItem queueItem = QueueItem.builder().id("q-1").claimedBy(moderator).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of());
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any())).thenReturn(List.of());
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.empty());
        when(queueItemRepository.findByTypeAndRefId(QueueType.PACKING, orderId.toString()))
                .thenReturn(Optional.of(queueItem));

        OrderDetailResponse result = orderService.getOrderDetail(email, orderId);

        assertThat(result.getClaimedBy()).isEqualTo(moderator.getId().toString());
    }

    @Test
    void getOrderDetail_paidAtIsNull_whenNoPaymentRecordExists() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId)
                .buyer(member)
                .warehouse(warehouse1)
                .status(OrderStatus.PENDING_PAYMENT)
                .paymentMethod(OrderPaymentMethod.WALLET)
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of());
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any())).thenReturn(List.of());
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.empty());

        OrderDetailResponse result = orderService.getOrderDetail(email, orderId);

        assertThat(result.getPaidAt()).isNull();
        assertThat(result.getItems()).isEmpty();
    }

    @Test
    void getOrderDetail_mapsCancelReasonAndCancelledAt_whenOrderWasAutoCancelled() {
        UUID orderId = UUID.randomUUID();
        Instant cancelledAt = Instant.parse("2026-01-01T00:20:00Z");
        Order order = Order.builder()
                .id(orderId)
                .buyer(member)
                .warehouse(warehouse1)
                .status(OrderStatus.CANCELLED)
                .paymentMethod(OrderPaymentMethod.WALLET)
                .cancelReason(CancelReason.PAYMENT_EXPIRED)
                .cancelledAt(cancelledAt)
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of());
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any())).thenReturn(List.of());
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.empty());

        OrderDetailResponse result = orderService.getOrderDetail(email, orderId);

        assertThat(result.getCancelReason()).isEqualTo("PAYMENT_EXPIRED");
        assertThat(result.getCancelledAt()).isEqualTo(cancelledAt);
    }

    @Test
    void cancelOrder_throwsNotFound_whenAccountDoesNotExist() {
        UUID orderId = UUID.randomUUID();
        when(accountRepository.findByEmail(email)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.cancelOrder(email, orderId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account không tồn tại");

        verify(orderRepository, never()).findById(any());
    }

    @Test
    void cancelOrder_throwsNotFound_whenOrderDoesNotExist() {
        UUID orderId = UUID.randomUUID();
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.cancelOrder(email, orderId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy đơn hàng.");
    }

    @Test
    void cancelOrder_throwsForbidden_whenOrderBelongsToAnotherBuyer() {
        UUID orderId = UUID.randomUUID();
        Account anotherMember = Account.builder().id(UUID.randomUUID()).email("other@example.com").build();
        Order order = Order.builder().id(orderId).buyer(anotherMember).status(OrderStatus.PAID).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(email, orderId))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Bạn không có quyền hủy đơn này.");

        verify(orderItemRepository, never()).findAllByOrder_Id(any());
        verify(walletRepository, never()).save(any());
    }

    @Test
    void cancelOrder_throwsConflictWithCode_whenOrderAlreadyPacked() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).buyer(member).status(OrderStatus.PACKING).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(email, orderId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Đơn đã đóng gói, không thể hủy.")
                .satisfies(ex -> assertThat(((ConflictException) ex).getCode())
                        .isEqualTo("CANNOT_CANCEL_AFTER_PACKING"));

        verify(walletRepository, never()).save(any());
    }

    // P3.7: nút "Huỷ đơn" ở màn chờ thanh toán — đơn chưa trả tiền vẫn phải hủy được
    @Test
    void cancelOrder_cancelsWithoutRefund_whenOrderStillPendingPayment() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000001")
                .buyer(member)
                .totalAmount(new BigDecimal("150000"))
                .status(OrderStatus.PENDING_PAYMENT)
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of());

        OrderCancelResponse response = orderService.cancelOrder(email, orderId);

        assertThat(response.getStatus()).isEqualTo(OrderStatus.CANCELLED.name());
        assertThat(order.getCancelReason()).isEqualTo(CancelReason.BUYER_CANCELLED);
        assertThat(order.getCancelledAt()).isNotNull();

        // Chưa thu tiền thì không được hoàn: cộng khống vào ví là tạo tiền từ không khí
        assertThat(response.getRefundAmount()).isNull();
        assertThat(order.getRefundAmount()).isNull();
        verify(walletRepository, never()).save(any());
        verify(walletTransactionRepository, never()).save(any());
        verify(queueService, never()).dequeue(any(), any());
    }

    @Test
    void cancelOrder_throwsConflictWithCode_whenOrderAlreadyCancelled() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).buyer(member).status(OrderStatus.CANCELLED).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(email, orderId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Đơn đã hủy trước đó.")
                .satisfies(ex -> assertThat(((ConflictException) ex).getCode())
                        .isEqualTo("ORDER_ALREADY_CANCELLED"));

        verify(walletRepository, never()).save(any());
    }

    @Test
    void cancelOrder_releasesReservedProducts_andCreditsExistingWallet() {
        UUID orderId = UUID.randomUUID();
        product1.setStatus(ProductStatus.RESERVED);
        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000001")
                .buyer(member)
                .status(OrderStatus.PAID)
                .totalAmount(new BigDecimal("245000"))
                .build();

        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).build();
        Wallet existingWallet = Wallet.builder().id(UUID.randomUUID()).member(member)
                .balance(new BigDecimal("50000")).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));
        when(walletRepository.findByMember_Id(member.getId())).thenReturn(Optional.of(existingWallet));
        when(platformFundRepository.save(any())).thenAnswer(invocation -> {
            PlatformFund saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(UUID.randomUUID());
            }
            return saved;
        });

        OrderCancelResponse response = orderService.cancelOrder(email, orderId);

        assertThat(response.getId()).isEqualTo(orderId.toString());
        assertThat(response.getStatus()).isEqualTo("CANCELLED");

        assertThat(product1.getStatus()).isEqualTo(ProductStatus.ON_SALE);
        verify(productRepository).save(product1);

        assertThat(existingWallet.getBalance()).isEqualTo(new BigDecimal("295000"));
        verify(walletRepository).save(existingWallet);

        ArgumentCaptor<WalletTransaction> txCaptor = ArgumentCaptor.forClass(WalletTransaction.class);
        verify(walletTransactionRepository, times(2)).save(txCaptor.capture());
        WalletTransaction memberTx = txCaptor.getAllValues().stream()
                .filter(tx -> tx.getWalletType() == WalletType.MEMBER).findFirst().orElseThrow();
        WalletTransaction platformTx = txCaptor.getAllValues().stream()
                .filter(tx -> tx.getWalletType() == WalletType.PLATFORM).findFirst().orElseThrow();

        assertThat(memberTx.getWalletId()).isEqualTo(existingWallet.getId());
        assertThat(memberTx.getType()).isEqualTo(WalletTransactionType.REFUND);
        assertThat(memberTx.getAmount()).isEqualTo(new BigDecimal("245000"));
        assertThat(memberTx.getRelatedOrder()).isEqualTo(order);
        assertThat(memberTx.getTransactionNo()).startsWith("WT-" + Year.now(ZoneOffset.UTC).getValue() + "-");
        assertThat(memberTx.getBalanceAfter()).isEqualByComparingTo(new BigDecimal("295000"));
        assertThat(memberTx.getRelatedOrderItem()).isNull();

        assertThat(platformTx.getType()).isEqualTo(WalletTransactionType.REFUND);
        assertThat(platformTx.getAmount()).isEqualByComparingTo(new BigDecimal("-245000"));
        assertThat(platformTx.getBalanceAfter()).isEqualByComparingTo(new BigDecimal("-245000"));
        assertThat(platformTx.getCounterpartTransaction()).isEqualTo(memberTx);
        assertThat(platformTx.getRelatedOrder()).isEqualTo(order);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getCancelReason()).isEqualTo(CancelReason.BUYER_CANCELLED);
        assertThat(order.getCancelledAt()).isNotNull();
        assertThat(order.getRefundAmount()).isEqualTo(new BigDecimal("245000"));
        verify(queueService).dequeue(QueueType.PACKING, orderId.toString());
    }

    @Test
    void cancelOrder_createsNewWallet_whenMemberHasNoWalletYet() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000002")
                .buyer(member)
                .status(OrderStatus.PAID)
                .totalAmount(new BigDecimal("100000"))
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of());
        when(walletRepository.findByMember_Id(member.getId())).thenReturn(Optional.empty());

        orderService.cancelOrder(email, orderId);

        ArgumentCaptor<Wallet> walletCaptor = ArgumentCaptor.forClass(Wallet.class);
        verify(walletRepository).save(walletCaptor.capture());
        assertThat(walletCaptor.getValue().getMember()).isEqualTo(member);
        assertThat(walletCaptor.getValue().getBalance()).isEqualTo(new BigDecimal("100000"));
    }

    @Test
    void cancelOrder_skipsProductsNotCurrentlyReserved() {
        UUID orderId = UUID.randomUUID();
        product1.setStatus(ProductStatus.SOLD);
        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000003")
                .buyer(member)
                .status(OrderStatus.PAID)
                .totalAmount(new BigDecimal("100000"))
                .build();
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));
        when(walletRepository.findByMember_Id(member.getId())).thenReturn(Optional.empty());

        orderService.cancelOrder(email, orderId);

        verify(productRepository, never()).save(product1);
        assertThat(product1.getStatus()).isEqualTo(ProductStatus.SOLD);
    }

    @Test
    void confirmReceipt_throwsNotFound_whenAccountDoesNotExist() {
        UUID orderId = UUID.randomUUID();
        when(accountRepository.findByEmail(email)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.confirmReceipt(email, orderId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account không tồn tại");

        verify(orderRepository, never()).findById(any());
    }

    @Test
    void confirmReceipt_throwsNotFound_whenOrderDoesNotExist() {
        UUID orderId = UUID.randomUUID();
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.confirmReceipt(email, orderId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy đơn hàng.");
    }

    @Test
    void confirmReceipt_throwsForbidden_whenOrderBelongsToAnotherBuyer() {
        UUID orderId = UUID.randomUUID();
        Account anotherMember = Account.builder().id(UUID.randomUUID()).email("other@example.com").build();
        Order order = Order.builder().id(orderId).buyer(anotherMember).status(OrderStatus.DELIVERED).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.confirmReceipt(email, orderId))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Bạn không có quyền xác nhận đơn này.");

        verify(orderItemRepository, never()).findAllByOrder_Id(any());
        verify(walletRepository, never()).save(any());
    }

    @Test
    void confirmReceipt_throwsConflictWithCode_whenOrderNotYetDelivered() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).buyer(member).status(OrderStatus.SHIPPING).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.confirmReceipt(email, orderId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Đơn chưa ở trạng thái đã giao, không thể xác nhận nhận hàng.")
                .satisfies(ex -> assertThat(((ConflictException) ex).getCode())
                        .isEqualTo("ORDER_NOT_DELIVERED_YET"));

        verify(walletRepository, never()).save(any());
    }

    @Test
    void confirmReceipt_marksProductsSold_andCompletesOrder_withoutPayingOutSellers() {
        UUID orderId = UUID.randomUUID();
        Account seller1 = Account.builder().id(UUID.randomUUID()).email("seller1@example.com").build();
        Account seller2 = Account.builder().id(UUID.randomUUID()).email("seller2@example.com").build();
        product1.setStatus(ProductStatus.RESERVED);
        product1.setMember(seller1);
        product2.setStatus(ProductStatus.RESERVED);
        product2.setMember(seller2);

        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000001")
                .buyer(member)
                .status(OrderStatus.DELIVERED)
                .build();

        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1)
                .priceAtOrder(new BigDecimal("220000"))
                .commissionRateApplied(new BigDecimal("0.10"))
                .build();
        OrderItem item2 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product2)
                .priceAtOrder(new BigDecimal("380000"))
                .commissionRateApplied(new BigDecimal("0.15"))
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1, item2));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));
        when(productRepository.findByIdForUpdate(product2.getId())).thenReturn(Optional.of(product2));

        OrderConfirmReceiptResponse response = orderService.confirmReceipt(email, orderId);

        assertThat(response.getId()).isEqualTo(orderId.toString());
        assertThat(response.getStatus()).isEqualTo("COMPLETED");

        assertThat(product1.getStatus()).isEqualTo(ProductStatus.SOLD);
        assertThat(product2.getStatus()).isEqualTo(ProductStatus.SOLD);
        verify(productRepository).save(product1);
        verify(productRepository).save(product2);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(order.getCompletedAt()).isNotNull();

        // Tiền giữ lại tới hết hạn trả hàng - không trả ngay lúc confirm-receipt nữa
        assertThat(order.getPayoutAt()).isNull();
        verify(walletRepository, never()).save(any());
        verify(walletTransactionRepository, never()).save(any());
        verify(platformFundRepository, never()).save(any());
    }

    @Test
    void confirmReceipt_doesNotTouchProduct_whenNoLongerReserved() {
        UUID orderId = UUID.randomUUID();
        Account seller = Account.builder().id(UUID.randomUUID()).email("seller@example.com").build();
        product1.setStatus(ProductStatus.SOLD);
        product1.setMember(seller);

        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000002")
                .buyer(member)
                .status(OrderStatus.DELIVERED)
                .build();

        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1)
                .priceAtOrder(new BigDecimal("100000"))
                .commissionRateApplied(new BigDecimal("0.10"))
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));

        orderService.confirmReceipt(email, orderId);

        verify(productRepository, never()).save(product1);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        verify(walletTransactionRepository, never()).save(any());
    }


    @Test
    void payoutOrder_paysEachSellerAndSetsPayoutAt() {
        UUID orderId = UUID.randomUUID();

        Account seller = Account.builder()
                .id(UUID.randomUUID())
                .email("seller@example.com")
                .build();

        product1.setMember(seller);

        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000003")
                .buyer(member)
                .status(OrderStatus.COMPLETED)
                .build();

        OrderItem item1 = OrderItem.builder()
                .id(UUID.randomUUID())
                .order(order)
                .product(product1)
                .priceAtOrder(new BigDecimal("220000"))
                .commissionRateApplied(new BigDecimal("0.10"))
                .build();

        Wallet sellerWallet = Wallet.builder()
                .id(UUID.randomUUID())
                .member(seller)
                .balance(BigDecimal.ZERO)
                .build();

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.of(order));

        when(orderItemRepository.findAllByOrder_Id(orderId))
                .thenReturn(List.of(item1));

        when(walletRepository.findByMember_Id(seller.getId()))
                .thenReturn(Optional.of(sellerWallet));

        orderService.payoutOrder(
                orderId,
                "Tự động chuyển tiền sau hạn trả hàng"
        );

        assertThat(sellerWallet.getBalance())
                .isEqualByComparingTo(new BigDecimal("198000"));

        assertThat(order.getPayoutAt()).isNotNull();
        // Tích điểm cho người mua chạy đúng một lần, cùng lúc payout
        verify(pointsService).awardForOrder(order);

        ArgumentCaptor<WalletTransaction> txCaptor =
                ArgumentCaptor.forClass(WalletTransaction.class);

        verify(walletTransactionRepository, times(3))
                .save(txCaptor.capture());

        WalletTransaction memberTx = txCaptor.getAllValues()
                .stream()
                .filter(tx -> tx.getWalletType() == WalletType.MEMBER)
                .findFirst()
                .orElseThrow();

        assertThat(memberTx.getType())
                .isEqualTo(WalletTransactionType.ORDER_PAYOUT);

        assertThat(memberTx.getNote())
                .isEqualTo("Tự động chuyển tiền sau hạn trả hàng");

        verify(orderRepository).save(order);
    }


    @Test
    void payoutOrder_doesNothing_whenAlreadyPaidOut() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000004")
                .buyer(member)
                .status(OrderStatus.COMPLETED)
                .payoutAt(Instant.now())
                .build();

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        orderService.payoutOrder(orderId, "note");

        verify(orderItemRepository, never()).findAllByOrder_Id(any());
        verify(walletTransactionRepository, never()).save(any());
        verify(orderRepository, never()).save(any());
        verify(pointsService, never()).awardForOrder(any());
        verifyNoInteractions(businessNotifications);
    }

    @Test
    void autoCompleteOrder_completesDeliveredOrder() {
        UUID orderId = UUID.randomUUID();
        product1.setStatus(ProductStatus.RESERVED);

        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000005")
                .buyer(member)
                .status(OrderStatus.DELIVERED)
                .build();

        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1)
                .priceAtOrder(new BigDecimal("100000"))
                .commissionRateApplied(new BigDecimal("0.10"))
                .build();

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(returnRequestRepository.existsByOrder_IdAndStatusIn(eq(orderId), any())).thenReturn(false);
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));

        orderService.autoCompleteOrder(orderId);

        assertThat(product1.getStatus()).isEqualTo(ProductStatus.SOLD);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(order.getCompletedAt()).isNotNull();
        verify(businessNotifications).product(eq(product1), eq(com.rehome.rehome.entity.enums.NotificationType.ORDER_UPDATE), anyString(), contains(order.getOrderNo()));
        verify(businessNotifications).order(eq(order), anyString(), anyString());
        orderService.autoCompleteOrder(orderId);
        verify(businessNotifications, times(1)).order(eq(order), anyString(), anyString());
    }

    @Test
    void autoCompleteOrder_doesNothing_whenReturnRequestStillOpen() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000006")
                .buyer(member)
                .status(OrderStatus.DELIVERED)
                .build();

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(returnRequestRepository.existsByOrder_IdAndStatusIn(eq(orderId), any())).thenReturn(true);

        orderService.autoCompleteOrder(orderId);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.DELIVERED);
        verify(orderItemRepository, never()).findAllByOrder_Id(any());
    }

    @Test
    void rateOrder_throwsNotFound_whenAccountDoesNotExist() {
        UUID orderId = UUID.randomUUID();
        when(accountRepository.findByEmail(email)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.rateOrder(email, orderId, new RateOrderRequest((short) 5, "Tốt", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account không tồn tại");

        verify(orderRepository, never()).findById(any());
    }

    @Test
    void rateOrder_throwsNotFound_whenOrderDoesNotExist() {
        UUID orderId = UUID.randomUUID();
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.rateOrder(email, orderId, new RateOrderRequest((short) 5, "Tốt", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy đơn hàng.");
    }

    @Test
    void rateOrder_throwsForbidden_whenOrderBelongsToAnotherBuyer() {
        UUID orderId = UUID.randomUUID();
        Account anotherMember = Account.builder().id(UUID.randomUUID()).email("other@example.com").build();
        Order order = Order.builder().id(orderId).buyer(anotherMember).status(OrderStatus.COMPLETED).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.rateOrder(email, orderId, new RateOrderRequest((short) 5, "Tốt", null)))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Bạn không có quyền đánh giá đơn này.");

        verify(orderRepository, never()).save(any());
    }

    @Test
    void rateOrder_throwsBadRequest_whenServiceRatingIsNull() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).buyer(member).status(OrderStatus.COMPLETED).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.rateOrder(email, orderId, new RateOrderRequest(null, "Tốt", null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("serviceRating phải từ 1 đến 5.");

        verify(orderRepository, never()).save(any());
    }

    @Test
    void rateOrder_throwsBadRequest_whenServiceRatingOutOfRange() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).buyer(member).status(OrderStatus.COMPLETED).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.rateOrder(email, orderId, new RateOrderRequest((short) 6, "Tốt", null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("serviceRating phải từ 1 đến 5.");

        verify(orderRepository, never()).save(any());
    }

    @Test
    void rateOrder_throwsConflictWithCode_whenOrderNotCompleted() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).buyer(member).status(OrderStatus.SHIPPING).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.rateOrder(email, orderId, new RateOrderRequest((short) 5, "Tốt", null)))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Chỉ đánh giá đơn đã hoàn tất.")
                .satisfies(ex -> assertThat(((ConflictException) ex).getCode())
                        .isEqualTo("ORDER_NOT_COMPLETED"));

        verify(orderRepository, never()).save(any());
    }

    @Test
    void rateOrder_throwsBadRequest_whenImageUrlIsNotOwnCloudinaryUrl() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).buyer(member).status(OrderStatus.COMPLETED).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.rateOrder(email, orderId,
                new RateOrderRequest((short) 5, "Tốt", List.of("https://evil.com/x.jpg"))))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("imageUrls chỉ được chứa ảnh đã upload qua hệ thống.");

        verify(orderRepository, never()).save(any());
    }

    @Test
    void rateOrder_savesRatingImageUrls_whenAllUrlsAreOwnCloudinaryUrls() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).buyer(member).status(OrderStatus.COMPLETED).build();
        List<String> imageUrls = List.of(
                "https://res.cloudinary.com/demo/image/upload/v1/order-ratings/a.jpg",
                "https://res.cloudinary.com/demo/image/upload/v1/order-ratings/b.jpg");

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        orderService.rateOrder(email, orderId, new RateOrderRequest((short) 5, "Tốt", imageUrls));

        assertThat(order.getRatingImageUrls()).isEqualTo(imageUrls);
        verify(orderRepository).save(order);
    }

    @Test
    void rateOrder_savesServiceRatingAndComment_whenOrderCompleted() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).buyer(member).status(OrderStatus.COMPLETED).build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        OrderRatingResponse response = orderService.rateOrder(
                email, orderId, new RateOrderRequest((short) 5, "Đóng gói cẩn thận, giao nhanh", null));

        assertThat(response.getId()).isEqualTo(orderId.toString());
        assertThat(response.getServiceRating()).isEqualTo((short) 5);
        assertThat(response.getComment()).isEqualTo("Đóng gói cẩn thận, giao nhanh");

        assertThat(order.getServiceRating()).isEqualTo((short) 5);
        assertThat(order.getRatingComment()).isEqualTo("Đóng gói cẩn thận, giao nhanh");
        assertThat(order.getRatedAt()).isNotNull();
        verify(orderRepository).save(order);
    }

    @Test
    void rateOrder_allowsOverwritingExistingRating() {
        UUID orderId = UUID.randomUUID();
        Instant firstRatedAt = Instant.parse("2026-01-01T00:00:00Z");
        Order order = Order.builder().id(orderId).buyer(member).status(OrderStatus.COMPLETED)
                .serviceRating((short) 2)
                .ratingComment("Giao chậm")
                .ratedAt(firstRatedAt)
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        OrderRatingResponse response = orderService.rateOrder(
                email, orderId, new RateOrderRequest((short) 5, "Sửa lại, giao ổn", null));

        assertThat(response.getServiceRating()).isEqualTo((short) 5);
        assertThat(response.getComment()).isEqualTo("Sửa lại, giao ổn");
        assertThat(order.getRatedAt()).isNotEqualTo(firstRatedAt);
    }

    // ---------------------------------------------------------------- F-062: tự hủy đơn khi GHN lỗi

    private Order carrierFailureOrder(UUID orderId, OrderStatus status) {
        return Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000777")
                .buyer(member)
                .status(status)
                .totalAmount(new BigDecimal("245000"))
                .build();
    }

    @Test
    void cancelOrderForCarrierFailure_doesNothing_whenOrderNoLongerExists() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        orderService.cancelOrderForCarrierFailure(orderId, "lost");

        verify(orderItemRepository, never()).findAllByOrder_Id(any());
        verify(orderRepository, never()).save(any());
        verify(walletRepository, never()).save(any());
        verify(walletTransactionRepository, never()).save(any());
    }

    // Webhook GHN có thể bắn trùng hoặc đến muộn: chỉ đơn đang PACKING/SHIPPING mới được hủy + hoàn tiền,
    // nếu không đơn đã giao/đã hoàn tất/đã hủy sẽ bị hoàn tiền lần hai.
    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"PACKING", "PACKED", "SHIPPING"}, mode = EnumSource.Mode.EXCLUDE)
    void cancelOrderForCarrierFailure_doesNothing_whenOrderIsNotInTransit(OrderStatus status) {
        UUID orderId = UUID.randomUUID();
        Order order = carrierFailureOrder(orderId, status);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        orderService.cancelOrderForCarrierFailure(orderId, "lost");

        assertThat(order.getStatus()).isEqualTo(status);
        assertThat(order.getRefundAmount()).isNull();
        verify(orderItemRepository, never()).findAllByOrder_Id(any());
        verify(orderRepository, never()).save(any());
        verify(walletRepository, never()).save(any());
        verify(walletTransactionRepository, never()).save(any());
    }

    @Test
    void cancelOrderForCarrierFailure_releasesProductsAndRefundsBuyer_whenOrderIsShipping() {
        UUID orderId = UUID.randomUUID();
        product1.setStatus(ProductStatus.RESERVED);
        Order order = carrierFailureOrder(orderId, OrderStatus.SHIPPING);
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).build();
        Wallet existingWallet = Wallet.builder().id(UUID.randomUUID()).member(member)
                .balance(new BigDecimal("50000")).build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));
        when(walletRepository.findByMember_Id(member.getId())).thenReturn(Optional.of(existingWallet));
        when(platformFundRepository.save(any())).thenAnswer(invocation -> {
            PlatformFund saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(UUID.randomUUID());
            }
            return saved;
        });

        orderService.cancelOrderForCarrierFailure(orderId, "Thất lạc trong quá trình vận chuyển");

        // Hàng chưa giao được thì nhả lại lên sàn
        assertThat(product1.getStatus()).isEqualTo(ProductStatus.ON_SALE);
        verify(productRepository).save(product1);

        // Hoàn 100% tổng tiền đơn vào ví người mua
        assertThat(existingWallet.getBalance()).isEqualTo(new BigDecimal("295000"));
        verify(walletRepository).save(existingWallet);

        ArgumentCaptor<WalletTransaction> txCaptor = ArgumentCaptor.forClass(WalletTransaction.class);
        verify(walletTransactionRepository, times(2)).save(txCaptor.capture());
        WalletTransaction memberTx = txCaptor.getAllValues().stream()
                .filter(tx -> tx.getWalletType() == WalletType.MEMBER).findFirst().orElseThrow();
        WalletTransaction platformTx = txCaptor.getAllValues().stream()
                .filter(tx -> tx.getWalletType() == WalletType.PLATFORM).findFirst().orElseThrow();

        assertThat(memberTx.getWalletId()).isEqualTo(existingWallet.getId());
        assertThat(memberTx.getType()).isEqualTo(WalletTransactionType.REFUND);
        assertThat(memberTx.getAmount()).isEqualByComparingTo(new BigDecimal("245000"));
        assertThat(memberTx.getBalanceAfter()).isEqualByComparingTo(new BigDecimal("295000"));
        assertThat(memberTx.getRelatedOrder()).isEqualTo(order);
        assertThat(memberTx.getTransactionNo()).startsWith("WT-" + Year.now(ZoneOffset.UTC).getValue() + "-");
        assertThat(memberTx.getNote()).isEqualTo(
                "Hoàn tiền do vận chuyển GHN lỗi - đơn OD-2026-000777 (Thất lạc trong quá trình vận chuyển)");

        // Bút toán đối ứng của quỹ nền tảng, ngược dấu (F-039)
        assertThat(platformTx.getType()).isEqualTo(WalletTransactionType.REFUND);
        assertThat(platformTx.getAmount()).isEqualByComparingTo(new BigDecimal("-245000"));
        assertThat(platformTx.getCounterpartTransaction()).isEqualTo(memberTx);
        assertThat(platformTx.getRelatedOrder()).isEqualTo(order);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getCancelReason()).isEqualTo(CancelReason.CARRIER_FAILED);
        assertThat(order.getCancelledAt()).isNotNull();
        assertThat(order.getRefundAmount()).isEqualByComparingTo(new BigDecimal("245000"));
        verify(orderRepository).save(order);
        verify(queueService).dequeue(QueueType.PACKING, orderId.toString());
    }

    @Test
    void cancelOrderForCarrierFailure_alsoCancels_whenOrderIsStillPacking() {
        UUID orderId = UUID.randomUUID();
        Order order = carrierFailureOrder(orderId, OrderStatus.PACKING);

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of());
        when(walletRepository.findByMember_Id(member.getId())).thenReturn(Optional.empty());

        orderService.cancelOrderForCarrierFailure(orderId, "Hủy vận đơn");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getCancelReason()).isEqualTo(CancelReason.CARRIER_FAILED);
        assertThat(order.getRefundAmount()).isEqualByComparingTo(new BigDecimal("245000"));
        verify(orderRepository).save(order);
    }

    @Test
    void cancelOrderForCarrierFailure_omitsReasonFromNote_whenReasonIsBlank() {
        UUID orderId = UUID.randomUUID();
        Order order = carrierFailureOrder(orderId, OrderStatus.SHIPPING);

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of());
        when(walletRepository.findByMember_Id(member.getId())).thenReturn(Optional.empty());

        orderService.cancelOrderForCarrierFailure(orderId, null);

        ArgumentCaptor<WalletTransaction> txCaptor = ArgumentCaptor.forClass(WalletTransaction.class);
        verify(walletTransactionRepository, times(2)).save(txCaptor.capture());
        WalletTransaction memberTx = txCaptor.getAllValues().stream()
                .filter(tx -> tx.getWalletType() == WalletType.MEMBER).findFirst().orElseThrow();

        assertThat(memberTx.getNote()).isEqualTo("Hoàn tiền do vận chuyển GHN lỗi - đơn OD-2026-000777");
    }

    @Test
    void cancelOrderForCarrierFailure_createsNewWallet_whenBuyerHasNoWalletYet() {
        UUID orderId = UUID.randomUUID();
        Order order = carrierFailureOrder(orderId, OrderStatus.SHIPPING);

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of());
        when(walletRepository.findByMember_Id(member.getId())).thenReturn(Optional.empty());

        orderService.cancelOrderForCarrierFailure(orderId, "lost");

        ArgumentCaptor<Wallet> walletCaptor = ArgumentCaptor.forClass(Wallet.class);
        verify(walletRepository).save(walletCaptor.capture());
        assertThat(walletCaptor.getValue().getMember()).isEqualTo(member);
        assertThat(walletCaptor.getValue().getBalance()).isEqualByComparingTo(new BigDecimal("245000"));
    }

    @Test
    void cancelOrderForCarrierFailure_skipsProductsNotCurrentlyReserved() {
        UUID orderId = UUID.randomUUID();
        product1.setStatus(ProductStatus.SOLD);
        Order order = carrierFailureOrder(orderId, OrderStatus.SHIPPING);
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));
        when(walletRepository.findByMember_Id(member.getId())).thenReturn(Optional.empty());

        orderService.cancelOrderForCarrierFailure(orderId, "lost");

        verify(productRepository, never()).save(any());
        assertThat(product1.getStatus()).isEqualTo(ProductStatus.SOLD);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    // ==================== refundOrderForReturn (F-132/F-136) ====================

    @Test
    void refundOrderForReturn_movesBothSoldAndReservedProductsToReturned() {
        UUID orderId = UUID.randomUUID();
        product1.setStatus(ProductStatus.SOLD);
        product2.setStatus(ProductStatus.RESERVED);

        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000777")
                .buyer(member)
                .status(OrderStatus.DELIVERED)
                .totalAmount(new BigDecimal("600000"))
                .build();
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).build();
        OrderItem item2 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product2).build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1, item2));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));
        when(productRepository.findByIdForUpdate(product2.getId())).thenReturn(Optional.of(product2));
        when(walletRepository.findByMember_Id(member.getId())).thenReturn(Optional.empty());

        orderService.refundOrderForReturn(orderId, "Hàng trả hợp lệ");

        assertThat(product1.getStatus()).isEqualTo(ProductStatus.RETURNED);
        assertThat(product2.getStatus()).isEqualTo(ProductStatus.RETURNED);
        verify(productRepository).save(product1);
        verify(productRepository).save(product2);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.RETURNED);
    }

    @Test
    void refundOrderForReturn_skipsProductsNotCurrentlySoldOrReserved() {
        UUID orderId = UUID.randomUUID();
        product1.setStatus(ProductStatus.ON_SALE);

        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000778")
                .buyer(member)
                .status(OrderStatus.DELIVERED)
                .totalAmount(new BigDecimal("220000"))
                .build();
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));
        when(walletRepository.findByMember_Id(member.getId())).thenReturn(Optional.empty());

        orderService.refundOrderForReturn(orderId, "Hàng trả hợp lệ");

        verify(productRepository, never()).save(any());
        assertThat(product1.getStatus()).isEqualTo(ProductStatus.ON_SALE);
    }

    // ==================== loadPayableOrders (P3.5) ====================

    private Order pendingOrder(UUID orderId, String orderNo, String totalAmount) {
        return Order.builder()
                .id(orderId)
                .orderNo(orderNo)
                .buyer(member)
                .totalAmount(new BigDecimal(totalAmount))
                .status(OrderStatus.PENDING_PAYMENT)
                .build();
    }

    @Test
    void loadPayableOrders_throwsOrderAlreadyPaid_whenOrderIsPaid() {
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(orderId, "OD-2026-000001", "150000");
        order.setStatus(OrderStatus.PAID);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.loadPayableOrders(email, List.of(orderId)))
                .isInstanceOf(ConflictException.class)
                .satisfies(ex -> assertThat(((ConflictException) ex).getCode()).isEqualTo("ORDER_ALREADY_PAID"));
    }

    @Test
    void loadPayableOrders_throwsOrderNotPending_whenOrderAlreadyCancelled() {
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(orderId, "OD-2026-000001", "150000");
        order.setStatus(OrderStatus.CANCELLED);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.loadPayableOrders(email, List.of(orderId)))
                .isInstanceOf(ConflictException.class)
                .satisfies(ex -> assertThat(((ConflictException) ex).getCode()).isEqualTo("ORDER_NOT_PENDING"));
    }

    @Test
    void loadPayableOrders_throwsForbidden_whenOrderBelongsToSomeoneElse() {
        UUID orderId = UUID.randomUUID();
        Account otherBuyer = Account.builder().id(UUID.randomUUID()).email("other@example.com").build();
        Order order = pendingOrder(orderId, "OD-2026-000001", "150000");
        order.setBuyer(otherBuyer);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.loadPayableOrders(email, List.of(orderId)))
                .isInstanceOf(ForbiddenException.class);
    }

    // ==================== payOrders (P3.3) ====================

    @Test
    void payOrders_rejectsMethodOtherThanWallet() {
        PayOrdersRequest request = new PayOrdersRequest(List.of(UUID.randomUUID().toString()), "VNPAY");

        assertThatThrownBy(() -> orderService.payOrders(email, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("WALLET");

        verify(walletRepository, never()).save(any());
    }

    @Test
    void payOrders_throwsInsufficientBalance_whenAvailableBalanceTooLow() {
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(orderId, "OD-2026-000001", "150000");

        // Số dư 200k nhưng đang khóa 100k cho yêu cầu rút -> khả dụng chỉ 100k
        Wallet wallet = Wallet.builder().id(UUID.randomUUID()).member(member)
                .balance(new BigDecimal("200000"))
                .lockedBalance(new BigDecimal("100000"))
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(walletRepository.findByMemberIdForUpdate(member.getId())).thenReturn(Optional.of(wallet));

        PayOrdersRequest request = new PayOrdersRequest(List.of(orderId.toString()), "WALLET");

        assertThatThrownBy(() -> orderService.payOrders(email, request))
                .isInstanceOf(ConflictException.class)
                .satisfies(ex -> assertThat(((ConflictException) ex).getCode()).isEqualTo("INSUFFICIENT_BALANCE"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        verify(walletRepository, never()).save(any());
        verify(walletTransactionRepository, never()).save(any());
    }

    @Test
    void payOrders_rejectsEmptyInputBeforeLoadingAccounts() {
        assertThatThrownBy(() -> orderService.payOrders(email, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> orderService.payOrders(email, new PayOrdersRequest(null, "WALLET")))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> orderService.payOrders(email, new PayOrdersRequest(List.of(), "WALLET")))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(accountRepository, walletRepository, orderRepository);
    }

    @Test
    void payOrders_rejectsMissingBuyerBeforeWalletDebit() {
        when(accountRepository.findByEmail(email)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> orderService.payOrders(email,
                new PayOrdersRequest(List.of(UUID.randomUUID().toString()), "WALLET")))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(walletRepository);
    }

    @Test
    void payOrders_rejectsMissingOrderBeforeWalletDebit() {
        UUID id = UUID.randomUUID();
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> orderService.payOrders(email,
                new PayOrdersRequest(List.of(id.toString()), "WALLET")))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(walletRepository);
    }

    @Test
    void payOrders_rejectsAnotherBuyersOrderBeforeWalletDebit() {
        UUID id = UUID.randomUUID();
        Order order = pendingOrder(id, "OD-WORKBOOK", "150000");
        order.setBuyer(Account.builder().id(UUID.randomUUID()).build());
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(id)).thenReturn(Optional.of(order));
        assertThatThrownBy(() -> orderService.payOrders(email,
                new PayOrdersRequest(List.of(id.toString()), "WALLET")))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(walletRepository);
    }

    @Test
    void payOrders_rejectsAlreadyPaidOrderBeforeWalletDebit() {
        assertWorkbookPaymentStatusRejected(OrderStatus.PAID, "ORDER_ALREADY_PAID");
    }

    @Test
    void payOrders_rejectsCancelledOrderBeforeWalletDebit() {
        assertWorkbookPaymentStatusRejected(OrderStatus.CANCELLED, "ORDER_NOT_PENDING");
    }

    private void assertWorkbookPaymentStatusRejected(OrderStatus status, String code) {
        UUID id = UUID.randomUUID();
        Order order = pendingOrder(id, "OD-WORKBOOK", "150000");
        order.setStatus(status);
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(id)).thenReturn(Optional.of(order));
        assertThatThrownBy(() -> orderService.payOrders(email,
                new PayOrdersRequest(List.of(id.toString()), "WALLET")))
                .isInstanceOf(ConflictException.class)
                .satisfies(error -> assertThat(((ConflictException) error).getCode()).isEqualTo(code));
        verifyNoInteractions(walletRepository);
    }

    @Test
    void payOrders_acceptsExactlyAvailableBalanceAndPreservesLockedFunds() {
        UUID id = UUID.randomUUID();
        Order order = pendingOrder(id, "OD-WORKBOOK", "150000");
        Wallet wallet = Wallet.builder().id(UUID.randomUUID()).member(member)
                .balance(new BigDecimal("200000")).lockedBalance(new BigDecimal("50000")).build();
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(id)).thenReturn(Optional.of(order));
        when(walletRepository.findByMemberIdForUpdate(member.getId())).thenReturn(Optional.of(wallet));
        when(platformFundRepository.findTopByOrderByIdAsc()).thenReturn(Optional.of(
                PlatformFund.builder().id(UUID.randomUUID()).balance(BigDecimal.ZERO).build()));

        PayOrdersResponse result = orderService.payOrders(email,
                new PayOrdersRequest(List.of(id.toString()), "WALLET"));

        assertThat(result.getWalletBalance()).isEqualByComparingTo("50000");
        assertThat(wallet.getLockedBalance()).isEqualByComparingTo("50000");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        verify(walletTransactionRepository, times(2)).save(any());
        verify(queueService).enqueue(eq(QueueType.PACKING), eq(id.toString()), any());
    }

    @Test
    void payOrders_debitsWalletAndMarksOrdersPaid() {
        UUID firstOrderId = UUID.randomUUID();
        UUID secondOrderId = UUID.randomUUID();
        Order firstOrder = pendingOrder(firstOrderId, "OD-2026-000001", "150000");
        Order secondOrder = pendingOrder(secondOrderId, "OD-2026-000002", "50000");

        Wallet wallet = Wallet.builder().id(UUID.randomUUID()).member(member)
                .balance(new BigDecimal("500000"))
                .lockedBalance(BigDecimal.ZERO)
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(firstOrderId)).thenReturn(Optional.of(firstOrder));
        when(orderRepository.findById(secondOrderId)).thenReturn(Optional.of(secondOrder));
        when(walletRepository.findByMemberIdForUpdate(member.getId())).thenReturn(Optional.of(wallet));
        when(platformFundRepository.findTopByOrderByIdAsc())
                .thenReturn(Optional.of(PlatformFund.builder().id(UUID.randomUUID())
                        .balance(BigDecimal.ZERO).build()));

        PayOrdersRequest request = new PayOrdersRequest(
                List.of(firstOrderId.toString(), secondOrderId.toString()), "WALLET");

        PayOrdersResponse response = orderService.payOrders(email, request);

        assertThat(response.getTotalAmount()).isEqualByComparingTo("200000");
        assertThat(response.getWalletBalance()).isEqualByComparingTo("300000");
        assertThat(response.getOrders()).hasSize(2);

        assertThat(firstOrder.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(secondOrder.getStatus()).isEqualTo(OrderStatus.PAID);
        verify(businessNotifications).order(eq(firstOrder), anyString(), anyString());
        verify(businessNotifications).order(eq(secondOrder), anyString(), anyString());
        assertThat(firstOrder.getPaymentMethod()).isEqualTo(OrderPaymentMethod.WALLET);
        assertThat(wallet.getBalance()).isEqualByComparingTo("300000");

        // Mỗi đơn một bút toán ví Member + một bút toán đối ứng quỹ nền tảng (ghi sổ kép F-039)
        ArgumentCaptor<WalletTransaction> captor = ArgumentCaptor.forClass(WalletTransaction.class);
        verify(walletTransactionRepository, times(4)).save(captor.capture());
        List<WalletTransaction> memberTransactions = captor.getAllValues().stream()
                .filter(tx -> tx.getWalletType() == WalletType.MEMBER)
                .toList();
        assertThat(memberTransactions).hasSize(2);
        assertThat(memberTransactions).allSatisfy(tx ->
                assertThat(tx.getType()).isEqualTo(WalletTransactionType.ORDER_PAYMENT));
        // Tiền ra khỏi ví nên bút toán phải âm
        assertThat(memberTransactions).extracting(WalletTransaction::getAmount)
                .containsExactly(new BigDecimal("-150000"), new BigDecimal("-50000"));
        verify(queueService).enqueue(eq(QueueType.PACKING), eq(firstOrderId.toString()), any());
        verify(queueService).enqueue(eq(QueueType.PACKING), eq(secondOrderId.toString()), any());
    }

    @Test
    void payOrders_doesNotChargeTwice_whenSameOrderIdRepeated() {
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(orderId, "OD-2026-000001", "150000");

        Wallet wallet = Wallet.builder().id(UUID.randomUUID()).member(member)
                .balance(new BigDecimal("500000"))
                .lockedBalance(BigDecimal.ZERO)
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(walletRepository.findByMemberIdForUpdate(member.getId())).thenReturn(Optional.of(wallet));
        when(platformFundRepository.findTopByOrderByIdAsc())
                .thenReturn(Optional.of(PlatformFund.builder().id(UUID.randomUUID())
                        .balance(BigDecimal.ZERO).build()));

        PayOrdersRequest request = new PayOrdersRequest(
                List.of(orderId.toString(), orderId.toString()), "WALLET");

        PayOrdersResponse response = orderService.payOrders(email, request);

        assertThat(response.getTotalAmount()).isEqualByComparingTo("150000");
        assertThat(wallet.getBalance()).isEqualByComparingTo("350000");
    }

    // ==================== applyGatewayPaymentSuccess (P3.2) ====================

    @Test
    void applyGatewayPaymentSuccess_marksPaid_whenOrderStillPendingPayment() {
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(orderId, "OD-2026-000001", "150000");

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(platformFundRepository.findTopByOrderByIdAsc())
                .thenReturn(Optional.of(PlatformFund.builder().id(UUID.randomUUID())
                        .balance(BigDecimal.ZERO).build()));

        orderService.applyGatewayPaymentSuccess(orderId, OrderPaymentMethod.VNPAY, "note");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(order.getPaymentMethod()).isEqualTo(OrderPaymentMethod.VNPAY);
        verify(walletRepository, never()).save(any());
        verify(queueService).enqueue(eq(QueueType.PACKING), eq(orderId.toString()), any());

        // Tiền cổng về phải vào thẳng quỹ nền tảng (PLATFORM, dương) ngay khi đơn chuyển PAID -
        // không có dòng này thì quỹ chỉ có tiền ra (payoutOrder) mà không có tiền vào cho đơn trả
        // qua cổng, quỹ sẽ âm dần theo thời gian dù mỗi cặp ghi sổ vẫn cân riêng lẻ.
        ArgumentCaptor<WalletTransaction> captor = ArgumentCaptor.forClass(WalletTransaction.class);
        verify(walletTransactionRepository).save(captor.capture());
        assertThat(captor.getValue().getType()).isEqualTo(WalletTransactionType.ORDER_PAYMENT);
        assertThat(captor.getValue().getWalletType()).isEqualTo(WalletType.PLATFORM);
        assertThat(captor.getValue().getAmount()).isEqualByComparingTo("150000");
    }

    // Đây là bug P3.2: IPN về muộn sau khi đơn tự hủy vì quá hạn thanh toán. Hàng đã nhả về sàn
    // nên tuyệt đối không được chốt lại đơn, tiền phải vào ví người mua.
    @Test
    void applyGatewayPaymentSuccess_refundsToWallet_whenOrderAlreadyCancelled() {
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(orderId, "OD-2026-000001", "150000");
        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelReason(CancelReason.PAYMENT_EXPIRED);

        Wallet wallet = Wallet.builder().id(UUID.randomUUID()).member(member)
                .balance(BigDecimal.ZERO).lockedBalance(BigDecimal.ZERO).build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(walletRepository.findByMember_Id(member.getId())).thenReturn(Optional.of(wallet));
        when(platformFundRepository.findTopByOrderByIdAsc())
                .thenReturn(Optional.of(PlatformFund.builder().id(UUID.randomUUID())
                        .balance(BigDecimal.ZERO).build()));

        orderService.applyGatewayPaymentSuccess(orderId, OrderPaymentMethod.VNPAY, "Hoàn tiền VNPay về muộn");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getRefundAmount()).isEqualByComparingTo("150000");
        assertThat(wallet.getBalance()).isEqualByComparingTo("150000");

        ArgumentCaptor<WalletTransaction> captor = ArgumentCaptor.forClass(WalletTransaction.class);
        verify(walletTransactionRepository, times(3)).save(captor.capture());
        // [0] tiền cổng về trước (PLATFORM, dương) - quỹ phải nhận tiền trước khi chuyển tiếp cho
        // người mua ở dưới, nếu không quỹ bị trừ mà chưa từng được cộng
        assertThat(captor.getAllValues().get(0).getType()).isEqualTo(WalletTransactionType.ORDER_PAYMENT);
        assertThat(captor.getAllValues().get(0).getWalletType()).isEqualTo(WalletType.PLATFORM);
        assertThat(captor.getAllValues().get(0).getAmount()).isEqualByComparingTo("150000");
        assertThat(captor.getAllValues().get(1).getType()).isEqualTo(WalletTransactionType.REFUND);
        verify(queueService, never()).enqueue(any(), any(), any());
    }

    @Test
    void applyGatewayPaymentSuccess_doesNothing_whenSameGatewayAlreadySettledOrder() {
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(orderId, "OD-2026-000001", "150000");
        order.setStatus(OrderStatus.PAID);
        order.setPaymentMethod(OrderPaymentMethod.VNPAY);

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        orderService.applyGatewayPaymentSuccess(orderId, OrderPaymentMethod.VNPAY, "note");

        assertThat(order.getRefundAmount()).isNull();
        verify(walletRepository, never()).save(any());
        verify(walletTransactionRepository, never()).save(any());
    }

    // Người mua bấm trả VNPay rồi đổi ý trả bằng ví trước khi IPN về: tiền VNPay vẫn về thật
    @Test
    void applyGatewayPaymentSuccess_refundsToWallet_whenOrderAlreadyPaidByAnotherMethod() {
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(orderId, "OD-2026-000001", "150000");
        order.setStatus(OrderStatus.PAID);
        order.setPaymentMethod(OrderPaymentMethod.WALLET);

        Wallet wallet = Wallet.builder().id(UUID.randomUUID()).member(member)
                .balance(BigDecimal.ZERO).lockedBalance(BigDecimal.ZERO).build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(walletRepository.findByMember_Id(member.getId())).thenReturn(Optional.of(wallet));
        when(platformFundRepository.findTopByOrderByIdAsc())
                .thenReturn(Optional.of(PlatformFund.builder().id(UUID.randomUUID())
                        .balance(BigDecimal.ZERO).build()));

        orderService.applyGatewayPaymentSuccess(orderId, OrderPaymentMethod.VNPAY, "Hoàn tiền VNPay trùng");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(wallet.getBalance()).isEqualByComparingTo("150000");
    }

    // ==================== getOrderDetail: field cho màn chi tiết đơn (P4.1) ====================

    @Test
    void getOrderDetail_exposesPaymentDeadlineWarehouseIdAndReturnInfo() {
        UUID orderId = UUID.randomUUID();
        UUID returnRequestId = UUID.randomUUID();
        Instant paymentDeadline = Instant.parse("2026-01-01T00:15:00Z");
        Instant deliveredAt = Instant.parse("2026-01-05T00:00:00Z");

        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000001")
                .buyer(member)
                .warehouse(warehouse1)
                .status(OrderStatus.DELIVERED)
                .createdAt(Instant.parse("2026-01-01T00:00:00Z"))
                .paymentMethod(OrderPaymentMethod.VNPAY)
                .subtotal(new BigDecimal("600000"))
                .shippingFee(new BigDecimal("25000"))
                .totalAmount(new BigDecimal("625000"))
                .paymentDeadline(paymentDeadline)
                .deliveredAt(deliveredAt)
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of());
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any())).thenReturn(List.of());
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.empty());
        when(returnRequestRepository.findFirstByOrder_IdOrderByCreatedAtDesc(orderId))
                .thenReturn(Optional.of(ReturnRequest.builder().id(returnRequestId).order(order).build()));

        OrderDetailResponse result = orderService.getOrderDetail(email, orderId);

        assertThat(result.getPaymentDeadline()).isEqualTo(paymentDeadline);
        assertThat(result.getWarehouseId()).isEqualTo(warehouse1.getId().toString());
        assertThat(result.getReturnRequestId()).isEqualTo(returnRequestId.toString());
        // 3 ngày kể từ lúc GHN báo đã giao, khớp app.return.request-window-days
        assertThat(result.getReturnDeadline()).isEqualTo(deliveredAt.plus(3, ChronoUnit.DAYS));
    }

    @Test
    void getOrderDetail_usesStoredReturnDeadline_evenWhenConfigChangedLater() {
        UUID orderId = UUID.randomUUID();
        Instant deliveredAt = Instant.parse("2026-01-05T00:00:00Z");
        Instant storedReturnDeadline = deliveredAt.plus(3, ChronoUnit.DAYS);

        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000001")
                .buyer(member)
                .warehouse(warehouse1)
                .status(OrderStatus.DELIVERED)
                .createdAt(Instant.parse("2026-01-01T00:00:00Z"))
                .paymentMethod(OrderPaymentMethod.VNPAY)
                .subtotal(new BigDecimal("600000"))
                .shippingFee(new BigDecimal("25000"))
                .totalAmount(new BigDecimal("625000"))
                .paymentDeadline(Instant.parse("2026-01-01T00:15:00Z"))
                .deliveredAt(deliveredAt)
                .returnDeadline(storedReturnDeadline)
                .build();

        // Admin đổi cấu hình sang 10 ngày sau khi đơn đã giao - hạn đã lưu trong đơn không đổi theo
// Hạn đã lưu thì không đọc lại config
        verify(systemConfigReader, never())
                .getInt(eq(SystemConfigKeys.RETURN_REQUEST_WINDOW_DAYS), anyInt());        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of());
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any())).thenReturn(List.of());
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.empty());
        when(returnRequestRepository.findFirstByOrder_IdOrderByCreatedAtDesc(orderId)).thenReturn(Optional.empty());

        OrderDetailResponse result = orderService.getOrderDetail(email, orderId);

        assertThat(result.getReturnDeadline()).isEqualTo(storedReturnDeadline);
    }

    @Test
    void getOrderDetail_returnFieldsAreNull_whenOrderNotDeliveredYet() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000001")
                .buyer(member)
                .warehouse(warehouse1)
                .status(OrderStatus.PENDING_PAYMENT)
                .createdAt(Instant.parse("2026-01-01T00:00:00Z"))
                .paymentMethod(OrderPaymentMethod.VNPAY)
                .subtotal(new BigDecimal("600000"))
                .shippingFee(new BigDecimal("25000"))
                .totalAmount(new BigDecimal("625000"))
                .paymentDeadline(Instant.parse("2026-01-01T00:15:00Z"))
                .build();

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of());
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(any())).thenReturn(List.of());
        when(paymentRepository.findByOrder_Id(orderId)).thenReturn(Optional.empty());
        when(returnRequestRepository.findFirstByOrder_IdOrderByCreatedAtDesc(orderId))
                .thenReturn(Optional.empty());

        OrderDetailResponse result = orderService.getOrderDetail(email, orderId);

        assertThat(result.getReturnRequestId()).isNull();
        // Chưa giao thì chưa có mốc nào để tính hạn trả hàng
        assertThat(result.getReturnDeadline()).isNull();
    }

    // ==================== getTracking: màn theo dõi vận chuyển (P4.2) ====================

    private Order shippingOrder(UUID orderId, Instant expectedDeliveryDate) {
        return Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000001")
                .buyer(member)
                .warehouse(warehouse1)
                .status(OrderStatus.SHIPPING)
                .ghnTrackingCode("GHN123456789")
                .expectedDeliveryDate(expectedDeliveryDate)
                .build();
    }

    private OrderTrackingEvent trackingEvent(Order order, String status, String description,
                                             String location, Instant occurredAt) {
        return OrderTrackingEvent.builder()
                .id(UUID.randomUUID())
                .order(order)
                .ghnStatus(status)
                .description(description)
                .location(location)
                .occurredAt(occurredAt)
                .build();
    }

    @Test
    void getTracking_mapsExpectedDeliveryDateAndEventLocation() {
        UUID orderId = UUID.randomUUID();
        Instant expected = Instant.parse("2026-01-07T10:00:00Z");
        Instant firstAt = Instant.parse("2026-01-05T08:00:00Z");
        Instant secondAt = Instant.parse("2026-01-06T09:00:00Z");

        Order order = shippingOrder(orderId, expected);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderTrackingEventRepository.findAllByOrder_IdOrderByOccurredAtAsc(orderId))
                .thenReturn(List.of(
                        trackingEvent(order, "picked", "Đã lấy hàng", "Kho Quận 7", firstAt),
                        trackingEvent(order, "delivering", "Đang giao", "Kho Bình Thạnh", secondAt)));

        OrderTrackingResponse result = orderService.getTracking(email, orderId);

        assertThat(result.getGhnTrackingCode()).isEqualTo("GHN123456789");
        assertThat(result.getExpectedDeliveryDate()).isEqualTo(expected);
        assertThat(result.getHasIssue()).isFalse();
        assertThat(result.getIssueNote()).isNull();

        assertThat(result.getEvents()).hasSize(2);
        assertThat(result.getEvents().get(0).getStatus()).isEqualTo("picked");
        assertThat(result.getEvents().get(0).getLocation()).isEqualTo("Kho Quận 7");
        assertThat(result.getEvents().get(0).getTimestamp()).isEqualTo(firstAt);
        assertThat(result.getEvents().get(1).getTimestamp()).isEqualTo(secondAt);
    }

    @Test
    void getTracking_flagsIssue_whenLatestEventIsDeliveryFail() {
        UUID orderId = UUID.randomUUID();
        Order order = shippingOrder(orderId, null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderTrackingEventRepository.findAllByOrder_IdOrderByOccurredAtAsc(orderId))
                .thenReturn(List.of(
                        trackingEvent(order, "delivering", "Đang giao", null,
                                Instant.parse("2026-01-05T08:00:00Z")),
                        trackingEvent(order, "delivery_fail", "Khách không nghe máy", null,
                                Instant.parse("2026-01-06T09:00:00Z"))));

        OrderTrackingResponse result = orderService.getTracking(email, orderId);

        assertThat(result.getHasIssue()).isTrue();
        assertThat(result.getIssueNote()).isEqualTo("Khách không nghe máy");
    }

    // Giao hụt rồi giao lại thành công thì không còn là sự cố nữa - chỉ xét sự kiện mới nhất
    @Test
    void getTracking_clearsIssue_whenRedeliverySucceededAfterFailure() {
        UUID orderId = UUID.randomUUID();
        Order order = shippingOrder(orderId, null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderTrackingEventRepository.findAllByOrder_IdOrderByOccurredAtAsc(orderId))
                .thenReturn(List.of(
                        trackingEvent(order, "delivery_fail", "Khách không nghe máy", null,
                                Instant.parse("2026-01-05T08:00:00Z")),
                        trackingEvent(order, "delivered", "Giao thành công", null,
                                Instant.parse("2026-01-06T09:00:00Z"))));

        OrderTrackingResponse result = orderService.getTracking(email, orderId);

        assertThat(result.getHasIssue()).isFalse();
        assertThat(result.getIssueNote()).isNull();
    }

    @Test
    void getTracking_hasIssueIsFalse_whenNoEventYet() {
        UUID orderId = UUID.randomUUID();
        Order order = shippingOrder(orderId, null);

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderTrackingEventRepository.findAllByOrder_IdOrderByOccurredAtAsc(orderId))
                .thenReturn(List.of());

        OrderTrackingResponse result = orderService.getTracking(email, orderId);

        assertThat(result.getHasIssue()).isFalse();
        assertThat(result.getEvents()).isEmpty();
    }

    // ==================== getSoldOrders ====================

    /** Đơn của người mua khác, chứa hàng do `seller` ký gửi. */
    private Order soldOrder(UUID orderId, OrderStatus status) {
        return Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000777")
                .buyer(Account.builder().id(UUID.randomUUID()).email("buyer@example.com").build())
                .warehouse(warehouse1)
                .status(status)
                .totalAmount(new BigDecimal("250000"))
                .createdAt(Instant.parse("2026-10-01T00:00:00Z"))
                .build();
    }

    private OrderItem soldItem(Order order, Product product, String price, String commissionRate) {
        return OrderItem.builder()
                .id(UUID.randomUUID())
                .order(order)
                .product(product)
                .priceAtOrder(new BigDecimal(price))
                .commissionRateApplied(new BigDecimal(commissionRate))
                .taxRateApplied(BigDecimal.ZERO)
                .termApplied((short) 1)
                .build();
    }

    @Test
    void getSoldOrders_defaultStatuses_excludePendingPaymentAndCancelled() {
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findOrdersContainingSellerItems(eq(member.getId()), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        orderService.getSoldOrders(email, null, 0, 20);

        ArgumentCaptor<List<OrderStatus>> statuses = ArgumentCaptor.forClass(List.class);
        verify(orderRepository).findOrdersContainingSellerItems(
                eq(member.getId()), statuses.capture(), any(Pageable.class));

        assertThat(statuses.getValue())
                .containsExactly(OrderStatus.PAID, OrderStatus.PACKING, OrderStatus.PACKED, OrderStatus.SHIPPING,
                        OrderStatus.DELIVERED, OrderStatus.COMPLETED, OrderStatus.RETURNED)
                .doesNotContain(OrderStatus.PENDING_PAYMENT, OrderStatus.CANCELLED);
    }

    @Test
    void getSoldOrders_explicitStatusIsHonoured() {
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findOrdersContainingSellerItems(eq(member.getId()), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        orderService.getSoldOrders(email, "CANCELLED", 0, 20);

        ArgumentCaptor<List<OrderStatus>> statuses = ArgumentCaptor.forClass(List.class);
        verify(orderRepository).findOrdersContainingSellerItems(
                eq(member.getId()), statuses.capture(), any(Pageable.class));

        assertThat(statuses.getValue()).containsExactly(OrderStatus.CANCELLED);
    }

    @Test
    void getSoldOrders_throwsBadRequest_whenStatusIsNotAValidOrderStatus() {
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));

        assertThatThrownBy(() -> orderService.getSoldOrders(email, "NOPE", 0, 20))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("status không hợp lệ: NOPE");

        verify(orderRepository, never()).findOrdersContainingSellerItems(any(), any(), any());
    }

    @Test
    void getSoldOrders_skipsItemQuery_whenNoOrdersFound() {
        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findOrdersContainingSellerItems(eq(member.getId()), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        SoldOrderListResponse result = orderService.getSoldOrders(email, null, 0, 20);

        assertThat(result.getOrders().getContent()).isEmpty();
        verify(orderItemRepository, never()).findSellerItemsByOrderIds(any(), any());
    }

    // Tiền hiển thị phải khớp công thức payout của confirmReceipt: giá - hoa hồng
    @Test
    void getSoldOrders_sumsOnlySellerItems_andComputesNetAmount() {
        UUID orderId = UUID.randomUUID();
        Order order = soldOrder(orderId, OrderStatus.SHIPPING);
        OrderItem mine = soldItem(order, product1, "220000", "0.10");

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findOrdersContainingSellerItems(eq(member.getId()), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(order)));
        when(orderItemRepository.findSellerItemsByOrderIds(List.of(orderId), member.getId()))
                .thenReturn(List.of(mine));
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(List.of("Q7-AK-000845")))
                .thenReturn(List.of());

        SoldOrderListResponse result = orderService.getSoldOrders(email, null, 0, 20);

        assertThat(result.getOrders().getContent()).hasSize(1);
        SoldOrderResponse sold = result.getOrders().getContent().get(0);

        assertThat(sold.getOrderId()).isEqualTo(orderId.toString());
        assertThat(sold.getStatus()).isEqualTo("SHIPPING");
        assertThat(sold.getWarehouseName()).isEqualTo("Kho Quận 7");
        assertThat(sold.getItemCount()).isEqualTo(1);
        // Đơn 250000 nhưng món của người bán chỉ 220000 - subtotal là của người bán, không của đơn
        assertThat(sold.getSubtotal()).isEqualByComparingTo("220000");
        assertThat(sold.getNetAmount()).isEqualByComparingTo("198000");
        assertThat(sold.getPaidOut()).isFalse();
        assertThat(sold.getItems()).hasSize(1);
        assertThat(sold.getItems().get(0).getCommission()).isEqualByComparingTo("22000");
        assertThat(sold.getItems().get(0).getNetAmount()).isEqualByComparingTo("198000");
    }

    @Test
    void getSoldOrders_marksPaidOut_whenOrderIsCompleted() {
        UUID orderId = UUID.randomUUID();
        Order order = soldOrder(orderId, OrderStatus.COMPLETED);
        order.setCompletedAt(Instant.parse("2026-10-05T00:00:00Z"));

        when(accountRepository.findByEmail(email)).thenReturn(Optional.of(member));
        when(orderRepository.findOrdersContainingSellerItems(eq(member.getId()), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(order)));
        when(orderItemRepository.findSellerItemsByOrderIds(List.of(orderId), member.getId()))
                .thenReturn(List.of(soldItem(order, product1, "220000", "0.10")));
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(List.of("Q7-AK-000845")))
                .thenReturn(List.of());

        SoldOrderListResponse result = orderService.getSoldOrders(email, null, 0, 20);

        SoldOrderResponse sold = result.getOrders().getContent().get(0);
        assertThat(sold.getPaidOut()).isTrue();
        assertThat(sold.getCompletedAt()).isEqualTo(Instant.parse("2026-10-05T00:00:00Z"));
    }

    // ==================== getWarehouseSoldOrders ====================

    private Account moderatorOf(Warehouse warehouse) {
        return Account.builder().id(UUID.randomUUID()).email("mod@example.com")
                .role(Role.MODERATOR).warehouse(warehouse).build();
    }

    @Test
    void getWarehouseSoldOrders_throwsForbidden_whenModeratorHasNoWarehouse() {
        Account moderator = moderatorOf(null);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));

        assertThatThrownBy(() -> orderService.getWarehouseSoldOrders("mod@example.com", null, 0, 20))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Bạn chưa được phân công quản lý kho nào.");

        verify(orderRepository, never()).findByWarehouse_IdAndStatusIn(any(), any(), any());
    }

    @Test
    void getWarehouseSoldOrders_defaultStatuses_excludePendingPaymentAndCancelled() {
        Account moderator = moderatorOf(warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findByWarehouse_IdAndStatusIn(eq(warehouse1.getId()), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        orderService.getWarehouseSoldOrders("mod@example.com", null, 0, 20);

        ArgumentCaptor<List<OrderStatus>> statuses = ArgumentCaptor.forClass(List.class);
        verify(orderRepository).findByWarehouse_IdAndStatusIn(
                eq(warehouse1.getId()), statuses.capture(), any(Pageable.class));

        assertThat(statuses.getValue())
                .containsExactly(OrderStatus.PAID, OrderStatus.PACKING, OrderStatus.PACKED, OrderStatus.SHIPPING,
                        OrderStatus.DELIVERED, OrderStatus.COMPLETED, OrderStatus.RETURNED)
                .doesNotContain(OrderStatus.PENDING_PAYMENT, OrderStatus.CANCELLED);
    }

    @Test
    void getWarehouseSoldOrders_explicitStatusIsHonoured() {
        Account moderator = moderatorOf(warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findByWarehouse_IdAndStatusIn(eq(warehouse1.getId()), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        orderService.getWarehouseSoldOrders("mod@example.com", "CANCELLED", 0, 20);

        ArgumentCaptor<List<OrderStatus>> statuses = ArgumentCaptor.forClass(List.class);
        verify(orderRepository).findByWarehouse_IdAndStatusIn(
                eq(warehouse1.getId()), statuses.capture(), any(Pageable.class));

        assertThat(statuses.getValue()).containsExactly(OrderStatus.CANCELLED);
    }

    @Test
    void getWarehouseSoldOrders_throwsBadRequest_whenStatusIsNotAValidOrderStatus() {
        Account moderator = moderatorOf(warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));

        assertThatThrownBy(() -> orderService.getWarehouseSoldOrders("mod@example.com", "NOPE", 0, 20))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("status không hợp lệ: NOPE");

        verify(orderRepository, never()).findByWarehouse_IdAndStatusIn(any(), any(), any());
    }

    // Đơn chứa hàng của nhiều người ký gửi khác nhau trong cùng kho - không lọc theo người
    // bán như getSoldOrders, và lộ thông tin người nhận vì moderator cần đóng gói/giao.
    @Test
    void getWarehouseSoldOrders_returnsAllItemsRegardlessOfSeller_andExposesBuyerInfo() {
        UUID orderId = UUID.randomUUID();
        Account moderator = moderatorOf(warehouse1);
        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-2026-000888")
                .buyer(member)
                .warehouse(warehouse1)
                .status(OrderStatus.PACKING)
                .totalAmount(new BigDecimal("600000"))
                .shippingRecipientName("Tạ Thị Ngọc Anh")
                .shippingPhone("0912345678")
                .scannedCount(1)
                .createdAt(Instant.parse("2026-10-01T00:00:00Z"))
                .build();

        Account otherSeller = Account.builder().id(UUID.randomUUID()).email("other-seller@example.com").build();
        Product otherProduct = Product.builder().id("Q7-AK-000999").member(otherSeller).build();

        OrderItem item1 = soldItem(order, product1, "220000", "0.10");
        OrderItem item2 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(otherProduct)
                .priceAtOrder(new BigDecimal("380000")).commissionRateApplied(new BigDecimal("0.10"))
                .taxRateApplied(BigDecimal.ZERO).termApplied((short) 1).build();

        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findByWarehouse_IdAndStatusIn(eq(warehouse1.getId()), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(order)));
        when(orderItemRepository.findAllByOrder_IdInOrderByIdAsc(List.of(orderId)))
                .thenReturn(List.of(item1, item2));
        when(productPhotoRepository.findByProduct_IdInOrderByIdAsc(List.of(product1.getId())))
                .thenReturn(List.of());

        WarehouseOrderListResponse result = orderService.getWarehouseSoldOrders("mod@example.com", null, 0, 20);

        assertThat(result.getOrders().getContent()).hasSize(1);
        WarehouseOrderResponse warehouseOrder = result.getOrders().getContent().get(0);

        assertThat(warehouseOrder.getId()).isEqualTo(orderId.toString());
        assertThat(warehouseOrder.getStatus()).isEqualTo("PACKING");
        assertThat(warehouseOrder.getItemCount()).isEqualTo(2);
        assertThat(warehouseOrder.getBuyerName()).isEqualTo("Tạ Thị Ngọc Anh");
        assertThat(warehouseOrder.getBuyerPhone()).isEqualTo("0912345678");
        assertThat(warehouseOrder.getScannedCount()).isEqualTo(1);
        assertThat(warehouseOrder.getTotalCount()).isEqualTo(2);
        assertThat(warehouseOrder.getTotalAmount()).isEqualByComparingTo("600000");
    }

    @Test
    void getWarehouseSoldOrders_skipsItemQuery_whenNoOrdersFound() {
        Account moderator = moderatorOf(warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findByWarehouse_IdAndStatusIn(eq(warehouse1.getId()), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        WarehouseOrderListResponse result = orderService.getWarehouseSoldOrders("mod@example.com", null, 0, 20);

        assertThat(result.getOrders().getContent()).isEmpty();
        verify(orderItemRepository).findAllByOrder_IdInOrderByIdAsc(List.of());
    }

    @Test
    void applyGatewayPaymentSuccess_doesNotRefundTwice_whenOrderAlreadyRefunded() {
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(orderId, "OD-2026-000001", "150000");
        order.setStatus(OrderStatus.CANCELLED);
        order.setRefundAmount(new BigDecimal("150000"));

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        orderService.applyGatewayPaymentSuccess(orderId, OrderPaymentMethod.VNPAY, "note");

        verify(walletRepository, never()).save(any());
        verify(walletTransactionRepository, never()).save(any());
    }

    // ==================== applyReturnedItemAction (API 88 / F-133) ====================

    @Test
    void applyReturnedItemAction_relist_movesReturnedProductBackOnSale() {
        UUID orderId = UUID.randomUUID();
        product1.setStatus(ProductStatus.RETURNED);
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).product(product1).build();

        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));

        orderService.applyReturnedItemAction(orderId, ReturnedItemAction.RELIST);

        assertThat(product1.getStatus()).isEqualTo(ProductStatus.ON_SALE);
        verify(productRepository).save(product1);
    }

    @Test
    void applyReturnedItemAction_returnToSeller_withdrawsReturnedProduct() {
        UUID orderId = UUID.randomUUID();
        product1.setStatus(ProductStatus.RETURNED);
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).product(product1).build();

        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));

        orderService.applyReturnedItemAction(orderId, ReturnedItemAction.RETURN_TO_SELLER);

        assertThat(product1.getStatus()).isEqualTo(ProductStatus.WITHDRAWN);
        verify(productRepository).save(product1);
    }

    @Test
    void applyReturnedItemAction_discard_destroysReturnedProduct() {
        UUID orderId = UUID.randomUUID();
        product1.setStatus(ProductStatus.RETURNED);
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).product(product1).build();

        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));

        orderService.applyReturnedItemAction(orderId, ReturnedItemAction.DISCARD);

        assertThat(product1.getStatus()).isEqualTo(ProductStatus.DESTROYED);
        verify(productRepository).save(product1);
    }

    @Test
    void applyReturnedItemAction_productNotReturned_doesNotTouchIt() {
        UUID orderId = UUID.randomUUID();
        product1.setStatus(ProductStatus.SOLD);
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).product(product1).build();

        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findByIdForUpdate(product1.getId())).thenReturn(Optional.of(product1));

        orderService.applyReturnedItemAction(orderId, ReturnedItemAction.RELIST);

        assertThat(product1.getStatus()).isEqualTo(ProductStatus.SOLD);
        verify(productRepository, never()).save(any());
    }

    // ---- packScan (API 69, F-127) ----

    @Test
    void packingPhotos_replaceEvidenceAndFreezeAfterShipment() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PACKING).build();
        Account moderator = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        var request = new com.rehome.rehome.dto.request.UpdatePackingPhotosRequest(List.of("https://cdn.example.com/packed.jpg"));
        assertThat(orderService.updatePackingPhotos("mod@example.com", orderId, request))
                .containsExactly("https://cdn.example.com/packed.jpg");
        assertThat(order.getPackingPhotoUrls()).containsExactly("https://cdn.example.com/packed.jpg");
        order.setGhnTrackingCode("GHN123");
        assertThatThrownBy(() -> orderService.updatePackingPhotos("mod@example.com", orderId,
                new com.rehome.rehome.dto.request.UpdatePackingPhotosRequest(List.of())))
                .isInstanceOf(ConflictException.class);
        assertThat(order.getPackingPhotoUrls()).containsExactly("https://cdn.example.com/packed.jpg");
    }

    @Test
    void packingPhotos_rejectsWrongWarehouseAndTooManyImages() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PAID).build();
        Account moderator = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        var request = new com.rehome.rehome.dto.request.UpdatePackingPhotosRequest(
                java.util.Collections.nCopies(6, "https://cdn.example.com/packed.jpg"));
        assertThatThrownBy(() -> orderService.updatePackingPhotos("mod@example.com", orderId, request))
                .isInstanceOf(BadRequestException.class);
        moderator.setWarehouse(Warehouse.builder().id(UUID.randomUUID()).build());
        assertThatThrownBy(() -> orderService.updatePackingPhotos("mod@example.com", orderId, request))
                .isInstanceOf(ForbiddenException.class);
        assertThat(order.getPackingPhotoUrls()).isEmpty();
        verify(orderRepository, never()).save(order);
    }

    @Test
    void packingPhotos_requiresOwnershipOfPackingTask() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PAID).build();
        Account moderator = moderatorWhoDoesNotHoldTask(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        assertThatThrownBy(() -> orderService.updatePackingPhotos("mod@example.com", orderId,
                new com.rehome.rehome.dto.request.UpdatePackingPhotosRequest(List.of("https://cdn.example.com/p.jpg"))))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.QUEUE_ITEM_NOT_CLAIMED_BY_YOU);
        verify(orderRepository, never()).save(order);
    }

    private Account moderatorWithWarehouse(Warehouse warehouse) {
        return Account.builder().id(UUID.randomUUID()).role(Role.MODERATOR).warehouse(warehouse).build();
    }

    // Moderator đang giữ việc đóng gói của đơn: dòng queue PACKING của đơn do chính moderator này nhận
    private Account claimingModerator(UUID orderId, Warehouse warehouse) {
        Account moderator = moderatorWithWarehouse(warehouse);
        QueueItem queueItem = QueueItem.builder().id(UUID.randomUUID().toString()).type(QueueType.PACKING)
                .refId(orderId.toString()).claimedBy(moderator).build();
        org.mockito.Mockito.lenient().when(queueItemRepository
                .findByTypeAndRefIdForUpdate(QueueType.PACKING, orderId.toString()))
                .thenReturn(Optional.of(queueItem));
        return moderator;
    }

    @Test
    void packScan_throwsNotFound_whenAccountDoesNotExist() {
        UUID orderId = UUID.randomUUID();
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.packScan(
                "mod@example.com", orderId, new PackScanRequest(product1.getId())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account không tồn tại");
    }

    @Test
    void packScan_throwsNotFound_whenOrderDoesNotExist() {
        UUID orderId = UUID.randomUUID();
        Account modTmp = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.packScan(
                "mod@example.com", orderId, new PackScanRequest(product1.getId())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Không tìm thấy đơn hàng.");
    }

    @Test
    void packScan_throwsForbidden_whenModeratorHasNoWarehouse() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).build();
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderatorWithWarehouse(null)));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.packScan(
                "mod@example.com", orderId, new PackScanRequest(product1.getId())))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Bạn không có quyền quét đơn này.");
    }

    @Test
    void packScan_throwsForbidden_whenOrderBelongsToAnotherWarehouse() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).build();
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderatorWithWarehouse(warehouse2)));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.packScan(
                "mod@example.com", orderId, new PackScanRequest(product1.getId())))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Bạn không có quyền quét đơn này.");

        verify(orderItemRepository, never()).findAllByOrder_Id(any());
    }

    @Test
    void packScan_throwsBadRequest_whenProductIdBlank() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).build();
        Account modTmp = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.packScan("mod@example.com", orderId, new PackScanRequest("  ")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("productId là bắt buộc.");
    }

    @Test
    void packScan_correctSku_firstScan_incrementsCountAndMovesToPacking() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PAID).scannedCount(0).build();
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).scanned(false).build();
        OrderItem item2 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product2).scanned(false).build();

        Account modTmp = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1, item2));

        PackScanResponse result = orderService.packScan(
                "mod@example.com", orderId, new PackScanRequest(product1.getId()));

        assertThat(result.getMatched()).isTrue();
        assertThat(result.getScannedCount()).isEqualTo(1);
        assertThat(result.getTotalCount()).isEqualTo(2);
        assertThat(result.getScannedProductId()).isEqualTo(product1.getId());
        assertThat(item1.getScanned()).isTrue();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PACKING);
        verify(orderItemRepository).save(item1);
        verify(orderRepository).save(order);
    }

    @Test
    void packScan_correctSku_alreadyScanned_doesNotIncrementAgain() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PACKING).scannedCount(1).build();
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).scanned(true).build();

        Account modTmp = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));

        PackScanResponse result = orderService.packScan(
                "mod@example.com", orderId, new PackScanRequest(product1.getId()));

        assertThat(result.getMatched()).isTrue();
        assertThat(result.getScannedCount()).isEqualTo(1);
        verify(orderItemRepository, never()).save(any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void packScan_wrongSku_productNotFoundAnywhere_throwsBadRequest() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PAID).scannedCount(0).build();
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).scanned(false).build();

        Account modTmp = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findById("NOT-A-SKU")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.packScan("mod@example.com", orderId, new PackScanRequest("NOT-A-SKU")))
                .isInstanceOf(BadRequestException.class);
        verify(orderItemRepository, never()).save(any());
    }

    @Test
    void packScan_wrongSku_belongsToAnotherOrderSameWarehouse_returnsGuidanceWithoutChangingProgress() {
        UUID orderId = UUID.randomUUID();
        UUID otherOrderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PAID).scannedCount(0).build();
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).scanned(false).build();

        product2.setWarehouse(warehouse1);
        product2.setName("Quần B");
        product2.setBrand(Brand.builder().id(UUID.randomUUID()).name("Adidas").build());
        Order otherOrder = Order.builder().id(otherOrderId).orderNo("OD-2026-000777").warehouse(warehouse1).build();
        OrderItem otherOrderItem = OrderItem.builder().id(UUID.randomUUID()).order(otherOrder).product(product2).build();

        Account modTmp = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findById(product2.getId())).thenReturn(Optional.of(product2));
        when(orderItemRepository.findActiveByProductIds(List.of(product2.getId()))).thenReturn(List.of(otherOrderItem));

        PackScanResponse result = orderService.packScan(
                "mod@example.com", orderId, new PackScanRequest(product2.getId()));

        assertThat(result.getMatched()).isFalse();
        assertThat(result.getScannedCount()).isZero();
        assertThat(result.getTotalCount()).isEqualTo(1);
        WrongItemDetail wrongItem = result.getWrongItem();
        assertThat(wrongItem.getProductId()).isEqualTo(product2.getId());
        assertThat(wrongItem.getName()).isEqualTo("Quần B");
        assertThat(wrongItem.getBrandName()).isEqualTo("Adidas");
        assertThat(wrongItem.getBelongsToOrderNo()).isEqualTo("OD-2026-000777");
        assertThat(wrongItem.getInstructions()).contains("Vui lòng đặt lại đúng vị trí trong kho");
        assertThat(item1.getScanned()).isFalse();
        verify(orderItemRepository, never()).save(any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void packScan_wrongSku_fromAnotherWarehouse_doesNotLeakProductDetails() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PAID).scannedCount(0).build();
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).scanned(false).build();

        // product2 thuộc warehouse2 - khác kho của moderator (warehouse1)
        Account modTmp = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));
        when(productRepository.findById(product2.getId())).thenReturn(Optional.of(product2));

        PackScanResponse result = orderService.packScan(
                "mod@example.com", orderId, new PackScanRequest(product2.getId()));

        assertThat(result.getMatched()).isFalse();
        assertThat(result.getWrongItem().getProductId()).isNull();
        assertThat(result.getWrongItem().getName()).isNull();
        assertThat(result.getWrongItem().getBelongsToOrderNo()).isNull();
        verify(orderItemRepository, never()).findActiveByProductIds(any());
        verify(orderItemRepository, never()).save(any());
    }

    // ---- packScan: khóa, claim, trạng thái, idempotency, audit ----

    private Account moderatorWhoDoesNotHoldTask(UUID orderId, Warehouse warehouse) {
        Account moderator = moderatorWithWarehouse(warehouse);
        Account other = moderatorWithWarehouse(warehouse);
        QueueItem queueItem = QueueItem.builder().id(UUID.randomUUID().toString()).type(QueueType.PACKING)
                .refId(orderId.toString()).claimedBy(other).build();
        when(queueItemRepository.findByTypeAndRefIdForUpdate(QueueType.PACKING, orderId.toString()))
                .thenReturn(Optional.of(queueItem));
        return moderator;
    }

    @Test
    void packScan_throwsNotClaimedByYou_whenAnotherModeratorHoldsTask() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PAID).scannedCount(0).build();
        Account modTmp = moderatorWhoDoesNotHoldTask(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.packScan(
                "mod@example.com", orderId, new PackScanRequest(product1.getId())))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.QUEUE_ITEM_NOT_CLAIMED_BY_YOU);
        verify(orderItemRepository, never()).save(any());
        verify(auditLogger, never()).logWarehouse(any(), any(Warehouse.class), any(), any(), any(), any(), any(), any());
    }

    @Test
    void packScan_throwsConflict_whenOrderAlreadyShipping() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.SHIPPING).scannedCount(1).build();
        Account modTmp = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.packScan(
                "mod@example.com", orderId, new PackScanRequest(product1.getId())))
                .isInstanceOf(ConflictException.class);
        verify(orderItemRepository, never()).save(any());
    }

    @Test
    void packScan_firstScan_writesOneAuditLog() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).orderNo("OD-1").warehouse(warehouse1)
                .status(OrderStatus.PAID).scannedCount(0).build();
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).scanned(false).build();
        Account moderator = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));

        orderService.packScan("mod@example.com", orderId, new PackScanRequest(product1.getId()));

        verify(auditLogger).logWarehouse(eq(moderator), eq(warehouse1),
                eq(com.rehome.rehome.entity.enums.WarehouseAuditGroup.PACKING), eq("SCAN_SKU"),
                eq("ORDER"), eq(orderId.toString()), eq("SUCCESS"), any());
    }

    @Test
    void packScan_duplicateScan_isNoOpAndWritesNoAuditLog() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PACKING).scannedCount(1).build();
        OrderItem item1 = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).scanned(true).build();
        Account modTmp = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_Id(orderId)).thenReturn(List.of(item1));

        orderService.packScan("mod@example.com", orderId, new PackScanRequest(product1.getId()));

        assertThat(order.getScannedCount()).isEqualTo(1);
        verify(auditLogger, never()).logWarehouse(any(), any(Warehouse.class), any(), any(), any(), any(), any(), any());
    }

    @Test
    void handoverToCarrier_transitionsOnlyPacked_andIsIdempotent() {
        UUID id = UUID.randomUUID();
        Account actor = moderatorWithWarehouse(warehouse1);
        Order order = Order.builder().id(id).warehouse(warehouse1).status(OrderStatus.PACKED).build();
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(actor));
        when(orderRepository.findByIdForUpdate(id)).thenReturn(Optional.of(order));
        assertThat(orderService.handoverToCarrier("mod@example.com", id).getStatus()).isEqualTo("SHIPPING");
        Instant first = order.getHandedOverAt();
        assertThat(first).isNotNull();
        orderService.handoverToCarrier("mod@example.com", id);
        assertThat(order.getHandedOverAt()).isEqualTo(first);
        verify(orderRepository).save(order);
        verify(queueService, org.mockito.Mockito.times(2)).dequeue(QueueType.PACKING, id.toString());
        order.setStatus(OrderStatus.PACKING);
        assertThatThrownBy(() -> orderService.handoverToCarrier("mod@example.com", id)).isInstanceOf(ConflictException.class);
        actor.setWarehouse(Warehouse.builder().id(UUID.randomUUID()).build());
        assertThatThrownBy(() -> orderService.handoverToCarrier("mod@example.com", id)).isInstanceOf(ForbiddenException.class);
    }

    // ---- createShipment ----

    @Test
    void createShipment_alreadyHasShipment_returnsExistingWithoutGhnOrAudit() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.SHIPPING)
                .ghnTrackingCode("GHN123").build();
        when(accountRepository.findByEmail("mod@example.com"))
                .thenReturn(Optional.of(moderatorWithWarehouse(warehouse1)));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        CreateShipmentResponse result = orderService.createShipment("mod@example.com", orderId);

        assertThat(result.getGhnTrackingCode()).isEqualTo("GHN123");
        verify(ghnApi, never()).createOrder(any(), any(), any());
        verify(auditLogger, never()).logWarehouse(any(), any(Warehouse.class), any(), any(), any(), any(), any(), any());
    }

    @Test
    void createShipment_throwsForbidden_whenOrderBelongsToAnotherWarehouse() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PACKING)
                .ghnTrackingCode("GHN123").build();
        when(accountRepository.findByEmail("mod@example.com"))
                .thenReturn(Optional.of(moderatorWithWarehouse(warehouse2)));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.createShipment("mod@example.com", orderId))
                .isInstanceOf(ForbiddenException.class);
        verify(ghnApi, never()).createOrder(any(), any(), any());
    }

    @Test
    void createShipment_throwsNotClaimedByYou_whenAnotherModeratorHoldsTask() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PACKING).build();
        Account modTmp = moderatorWhoDoesNotHoldTask(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.createShipment("mod@example.com", orderId))
                .isInstanceOf(AppException.class);
        verify(ghnApi, never()).createOrder(any(), any(), any());
    }

    @Test
    void createShipment_throwsConflict_whenNotFullyScanned() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PACKING).scannedCount(1).build();
        OrderItem scanned = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).scanned(true).build();
        OrderItem notScanned = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product2).scanned(false).build();
        Account modTmp = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId))
                .thenReturn(List.of(scanned, notScanned));

        assertThatThrownBy(() -> orderService.createShipment("mod@example.com", orderId))
                .isInstanceOf(ConflictException.class);
        verify(ghnApi, never()).createOrder(any(), any(), any());
    }

    @Test
    void createShipment_throwsConflict_whenOrderHasNoItems() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).status(OrderStatus.PACKING).scannedCount(0).build();
        Account modTmp = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of());

        assertThatThrownBy(() -> orderService.createShipment("mod@example.com", orderId))
                .isInstanceOf(ConflictException.class);
        verify(ghnApi, never()).createOrder(any(), any(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"2050-11-20T10:00:00+07:00", "2000-11-20T10:00:00+07:00", "invalid"})
    void createShipment_success_savesShipmentTimeShippingDequeuesAndLogs(String deliveryEstimate) {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).orderNo("OD-1").warehouse(warehouse1)
                .status(OrderStatus.PACKING).scannedCount(1).subtotal(new java.math.BigDecimal("100000"))
                .totalAmount(new java.math.BigDecimal("100000")).build();
        OrderItem item = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).scanned(true)
                .priceAtOrder(new java.math.BigDecimal("100000")).build();
        Account moderator = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of(item));

        com.rehome.rehome.dto.response.GhnOrderData data = new com.rehome.rehome.dto.response.GhnOrderData();
        data.setOrderCode("GHN999");
        data.setExpectedDeliveryTime(deliveryEstimate);
        com.rehome.rehome.dto.response.GhnCreateOrderResponse ghnResponse =
                new com.rehome.rehome.dto.response.GhnCreateOrderResponse();
        ghnResponse.setData(data);
        when(ghnApi.createOrder(any(), any(), any())).thenReturn(ghnResponse);

        java.time.Instant before = java.time.Instant.now();
        CreateShipmentResponse result = orderService.createShipment("mod@example.com", orderId);

        assertThat(result.getGhnTrackingCode()).isEqualTo("GHN999");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PACKED);
        if (deliveryEstimate.startsWith("2050")) {
            assertThat(order.getExpectedDeliveryDate()).isEqualTo(java.time.OffsetDateTime.parse(deliveryEstimate).toInstant());
        } else {
            assertThat(order.getExpectedDeliveryDate()).isNull();
        }
        assertThat(order.getShipmentCreatedAt()).isAfterOrEqualTo(before);
        verify(queueService, never()).dequeue(QueueType.PACKING, orderId.toString());
        verify(auditLogger).logWarehouse(eq(moderator), eq(warehouse1),
                eq(com.rehome.rehome.entity.enums.WarehouseAuditGroup.PACKING), eq("CREATE_SHIPMENT"),
                eq("ORDER"), eq(orderId.toString()), eq("SUCCESS"), any());
    }

    @Test
    void createShipment_ghnFailure_logsNothingAndKeepsShipmentEmpty() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).orderNo("OD-1").warehouse(warehouse1)
                .status(OrderStatus.PACKING).scannedCount(1).subtotal(new java.math.BigDecimal("100000"))
                .totalAmount(new java.math.BigDecimal("100000")).build();
        OrderItem item = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).scanned(true)
                .priceAtOrder(new java.math.BigDecimal("100000")).build();
        Account modTmp = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(modTmp));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of(item));
        when(ghnApi.createOrder(any(), any(), any())).thenThrow(new RuntimeException("boom"));

        assertThatThrownBy(() -> orderService.createShipment("mod@example.com", orderId))
                .isInstanceOf(com.rehome.rehome.exception.GhnException.class);

        assertThat(order.getShipmentCreatedAt()).isNull();
        assertThat(order.getGhnTrackingCode()).isNull();
        verify(auditLogger, never()).logWarehouse(any(), any(Warehouse.class), any(), any(), any(), any(), any(), any());
    }

    // ---- getShipmentLabel ----

    @Test
    void getShipmentLabel_throwsForbidden_whenOrderBelongsToAnotherWarehouse() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).ghnTrackingCode("GHN123").build();
        when(accountRepository.findByEmail("mod@example.com"))
                .thenReturn(Optional.of(moderatorWithWarehouse(warehouse2)));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.getShipmentLabel("mod@example.com", orderId, "A5"))
                .isInstanceOf(ForbiddenException.class);
        verify(ghnApi, never()).genPrintToken(any(), any(), any());
    }

    @Test
    void getShipmentLabel_throwsConflict_whenNoTrackingCode() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).warehouse(warehouse1).ghnTrackingCode("  ").build();
        when(accountRepository.findByEmail("mod@example.com"))
                .thenReturn(Optional.of(moderatorWithWarehouse(warehouse1)));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.getShipmentLabel("mod@example.com", orderId, "A5"))
                .isInstanceOf(ConflictException.class);
        verify(ghnApi, never()).genPrintToken(any(), any(), any());
    }

    @Test
    void getShipmentLabel_throwsGhnException_whenGhnCallFails() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).orderNo("OD-1").warehouse(warehouse1)
                .ghnTrackingCode("GHN123").build();
        when(accountRepository.findByEmail("mod@example.com"))
                .thenReturn(Optional.of(moderatorWithWarehouse(warehouse1)));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(ghnApi.genPrintToken(any(), any(), any())).thenThrow(new RuntimeException("boom"));

        assertThatThrownBy(() -> orderService.getShipmentLabel("mod@example.com", orderId, "A5"))
                .isInstanceOf(com.rehome.rehome.exception.GhnException.class);
    }

    @Test
    void getShipmentLabel_throwsGhnException_whenTokenIsBlank() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).orderNo("OD-1").warehouse(warehouse1)
                .ghnTrackingCode("GHN123").build();
        when(accountRepository.findByEmail("mod@example.com"))
                .thenReturn(Optional.of(moderatorWithWarehouse(warehouse1)));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        com.rehome.rehome.dto.response.GhnGenTokenResponse tokenResponse =
                new com.rehome.rehome.dto.response.GhnGenTokenResponse(200, "ok",
                        new com.rehome.rehome.dto.response.GhnGenTokenResponse.Data(""));
        when(ghnApi.genPrintToken(any(), any(), any())).thenReturn(tokenResponse);

        assertThatThrownBy(() -> orderService.getShipmentLabel("mod@example.com", orderId, "A5"))
                .isInstanceOf(com.rehome.rehome.exception.GhnException.class);
    }

    @Test
    void getShipmentLabel_success_buildsPrintA5Url() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).orderNo("OD-1").warehouse(warehouse1)
                .ghnTrackingCode("GHN123").build();
        when(accountRepository.findByEmail("mod@example.com"))
                .thenReturn(Optional.of(moderatorWithWarehouse(warehouse1)));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        com.rehome.rehome.dto.response.GhnGenTokenResponse tokenResponse =
                new com.rehome.rehome.dto.response.GhnGenTokenResponse(200, "ok",
                        new com.rehome.rehome.dto.response.GhnGenTokenResponse.Data("tok-abc"));
        when(ghnApi.genPrintToken(any(), any(), any())).thenReturn(tokenResponse);

        com.rehome.rehome.dto.response.ShipmentLabelResponse result =
                orderService.getShipmentLabel("mod@example.com", orderId, "A5");

        assertThat(result.getId()).isEqualTo(orderId.toString());
        assertThat(result.getGhnTrackingCode()).isEqualTo("GHN123");
        assertThat(result.getSize()).isEqualTo("A5");
        assertThat(result.getPrintUrl()).contains("/a5/public-api/printA5?token=tok-abc");
    }

    @Test
    void createShipment_populatesNewAddressV2FieldsAndFullAddresses() {
        UUID orderId = UUID.randomUUID();
        Warehouse hcmWarehouse = Warehouse.builder()
                .id(warehouse1.getId())
                .name("Điểm ký gửi ReHome TP.HCM")
                .phone("02838225566")
                .address("123 Nguyễn Thị Thập, Phường Tân Mỹ")
                .wardName("Phường Tân Mỹ")
                .wardCode("1003535")
                .provinceName("Hồ Chí Minh")
                .isNewAddress(true)
                .build();
        ShippingAddress buyerAddr = ShippingAddress.builder()
                .id(UUID.randomUUID())
                .wardName("Phường Sài Gòn")
                .wardCode("1003506")
                .provinceName("Hồ Chí Minh")
                .build();
        Order order = Order.builder()
                .id(orderId)
                .orderNo("OD-V2")
                .warehouse(hcmWarehouse)
                .shippingAddress(buyerAddr)
                .shippingRecipientName("Nguyễn Văn An")
                .shippingPhone("0900000011")
                .shippingAddressDetail("12 Nguyễn Huệ")
                .shippingWardName("Phường Sài Gòn")
                .shippingProvinceName("Hồ Chí Minh")
                .shippingIsNewAddress(true)
                .status(OrderStatus.PACKING)
                .scannedCount(1)
                .subtotal(new java.math.BigDecimal("100000"))
                .totalAmount(new java.math.BigDecimal("100000"))
                .build();
        OrderItem item = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).scanned(true)
                .priceAtOrder(new java.math.BigDecimal("100000")).build();
        Account moderator = claimingModerator(orderId, hcmWarehouse);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of(item));
        when(ghnShippingFeeCalculator.resolveWardIdOrNull("1003535", "Hồ Chí Minh", "Phường Tân Mỹ"))
                .thenReturn(1003535);
        when(ghnShippingFeeCalculator.resolveWardIdOrNull("1003506", "Hồ Chí Minh", "Phường Sài Gòn"))
                .thenReturn(1003506);

        com.rehome.rehome.dto.response.GhnOrderData data = new com.rehome.rehome.dto.response.GhnOrderData();
        data.setOrderCode("GHN-V2");
        com.rehome.rehome.dto.response.GhnCreateOrderResponse ghnResponse =
                new com.rehome.rehome.dto.response.GhnCreateOrderResponse();
        ghnResponse.setData(data);
        when(ghnApi.createOrder(any(), any(), any())).thenReturn(ghnResponse);

        orderService.createShipment("mod@example.com", orderId);

        ArgumentCaptor<com.rehome.rehome.dto.request.GhnCreateOrderRequest> captor =
                ArgumentCaptor.forClass(com.rehome.rehome.dto.request.GhnCreateOrderRequest.class);
        verify(ghnApi).createOrder(any(), any(), captor.capture());
        com.rehome.rehome.dto.request.GhnCreateOrderRequest req = captor.getValue();
        assertThat(req.getFromWardIdV2()).isEqualTo(1003535);
        assertThat(req.getFromAddressV2()).isEqualTo("123 Nguyễn Thị Thập, Phường Tân Mỹ, Hồ Chí Minh");
        assertThat(req.getFromAddress()).isEqualTo("123 Nguyễn Thị Thập, Phường Tân Mỹ, Hồ Chí Minh");
        assertThat(req.getToWardIdV2()).isEqualTo(1003506);
        assertThat(req.getToAddressV2()).isEqualTo("12 Nguyễn Huệ, Phường Sài Gòn, Hồ Chí Minh");
        assertThat(req.getToAddress()).isEqualTo("12 Nguyễn Huệ, Phường Sài Gòn, Hồ Chí Minh");
    }

    @Test
    void createShipment_demoFallback_createsLocalTrackingCodeWhenGhnFails() {
        ReflectionTestUtils.setField(orderService, "ghnDemoFallbackEnabled", true);
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).orderNo("OD-DEMO").warehouse(warehouse1)
                .status(OrderStatus.PACKING).scannedCount(1).subtotal(new java.math.BigDecimal("100000"))
                .totalAmount(new java.math.BigDecimal("100000")).build();
        OrderItem item = OrderItem.builder().id(UUID.randomUUID()).order(order).product(product1).scanned(true)
                .priceAtOrder(new java.math.BigDecimal("100000")).build();
        Account moderator = claimingModerator(orderId, warehouse1);
        when(accountRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(moderator));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrder_IdWithProductOrderByIdAsc(orderId)).thenReturn(List.of(item));
        when(ghnApi.createOrder(any(), any(), any())).thenThrow(new RuntimeException("Connect timed out"));

        CreateShipmentResponse result = orderService.createShipment("mod@example.com", orderId);

        assertThat(result.getGhnTrackingCode()).startsWith("LOCAL-OD-").hasSize(17);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PACKED);
        assertThat(order.getExpectedDeliveryDate()).isNotNull();
    }

    @Test
    void getShipmentLabel_demoFallback_returnsSignedLocalWaybillUrlForLocalTrackingCode() {
        ReflectionTestUtils.setField(orderService, "ghnDemoFallbackEnabled", true);
        ReflectionTestUtils.setField(orderService, "jwtSecret", "test-secret");
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().id(orderId).orderNo("OD-DEMO").warehouse(warehouse1)
                .ghnTrackingCode("LOCAL-OD-12345678").build();
        when(accountRepository.findByEmail("mod@example.com"))
                .thenReturn(Optional.of(moderatorWithWarehouse(warehouse1)));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        com.rehome.rehome.dto.response.ShipmentLabelResponse result =
                orderService.getShipmentLabel("mod@example.com", orderId, "A5");

        verify(ghnApi, never()).genPrintToken(any(), any(), any());
        assertThat(result.getGhnTrackingCode()).isEqualTo("LOCAL-OD-12345678");
        assertThat(result.getPrintUrl()).contains("/demo/ghn-simulator/orders/" + orderId + "/printA5?token=");
    }
}
