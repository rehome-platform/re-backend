package com.rehome.rehome.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rehome.rehome.component.AuditLogger;
import com.rehome.rehome.component.BusinessNotifications;
import com.rehome.rehome.dto.request.ConfirmTransferRequest;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.auth.OrganizationProfile;
import com.rehome.rehome.entity.enums.InvalidReturnChoice;
import com.rehome.rehome.entity.enums.NotificationTargetType;
import com.rehome.rehome.entity.enums.NotificationType;
import com.rehome.rehome.entity.enums.OrderPaymentMethod;
import com.rehome.rehome.entity.enums.OrderStatus;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.enums.ReturnRequestStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.enums.ShipBackStatus;
import com.rehome.rehome.entity.enums.TryOnSlot;
import com.rehome.rehome.entity.enums.UnclaimedReason;
import com.rehome.rehome.entity.enums.VerificationStatus;
import com.rehome.rehome.entity.marketplace.Brand;
import com.rehome.rehome.entity.marketplace.Category;
import com.rehome.rehome.entity.marketplace.ConsignmentForm;
import com.rehome.rehome.entity.marketplace.ConsignmentReceipt;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.ReturnRequest;
import com.rehome.rehome.entity.marketplace.ShippingAddress;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.service.QueueService;
import com.rehome.rehome.serviceImpl.ReturnRequestAutoExpireServiceImpl;
import com.rehome.rehome.serviceImpl.UnclaimedProductServiceImpl;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * B48 chạy trên SQL thật (H2): job quá hạn nhận lại hàng trả không hợp lệ chuyển món sang vô thừa nhận,
 * rồi Moderator chuyển giao món đó cho tổ chức từ thiện bằng đúng service của
 * {@code POST /products/{id}/unclaimed/confirm-transfer}.
 */
@DataJpaTest
class InvalidReturnUnclaimedFlowTest {

    @Autowired EntityManager em;
    @Autowired ProductRepository productRepository;
    @Autowired ReturnRequestRepository returnRequestRepository;
    @Autowired OrderItemRepository orderItemRepository;

    BusinessNotifications businessNotifications = mock(BusinessNotifications.class);
    AuditLogger auditLogger = mock(AuditLogger.class);
    OrganizationProfileRepository organizationProfileRepository = mock(OrganizationProfileRepository.class);

    ReturnRequestAutoExpireServiceImpl autoExpire;
    UnclaimedProductServiceImpl unclaimedProducts;

    Account seller;
    Account buyer;
    Account moderator;
    Warehouse warehouse;
    Category category;
    Brand brand;

    @BeforeEach
    void setup() {
        autoExpire = new ReturnRequestAutoExpireServiceImpl(returnRequestRepository, orderItemRepository,
                productRepository, mock(QueueService.class), businessNotifications, auditLogger);
        unclaimedProducts = new UnclaimedProductServiceImpl(auditLogger, productRepository,
                organizationProfileRepository, new ObjectMapper());

        warehouse = new Warehouse();
        warehouse.setName("Kho Quận 7");
        warehouse.setAddress("1 Nguyễn Văn Linh");
        warehouse.setWardName("Tân Phú");
        warehouse.setProvinceName("TP.HCM");
        warehouse.setLatitude(new BigDecimal("10.7300000"));
        warehouse.setLongitude(new BigDecimal("106.7200000"));
        warehouse.setOpeningHours("8h-17h");
        em.persist(warehouse);

        seller = persistAccount("seller@example.com", Role.MEMBER);
        buyer = persistAccount("buyer@example.com", Role.MEMBER);
        moderator = persistAccount("moderator@example.com", Role.MODERATOR);
        moderator.setWarehouse(warehouse);

        category = new Category();
        category.setName("Áo thun");
        category.setTryonSlot(TryOnSlot.TOP);
        em.persist(category);

        brand = new Brand();
        brand.setName("Routine");
        em.persist(brand);
        em.flush();
    }

    @Test
    @DisplayName("INVALID quá hạn, chưa nhận -> món UNCLAIMED, báo người mua, rồi confirm-transfer chuyển được sang DONATED")
    void overdueInvalidReturn_becomesUnclaimed_thenTransferable() {
        Product product = persistProduct("HCM-AT-000901", "Áo thun Routine xanh");
        ReturnRequest request = persistInvalidReturn(product, "ORD-B48-1", null, null);
        em.flush();
        em.clear();

        autoExpire.expireUncollectedInvalidReturns();
        em.flush();
        em.clear();

        Product unclaimed = productRepository.findById(product.getId()).orElseThrow();
        assertThat(unclaimed.getStatus()).isEqualTo(ProductStatus.UNCLAIMED);
        assertThat(unclaimed.getUnclaimedReason()).isEqualTo(UnclaimedReason.INVALID_RETURN_NOT_COLLECTED);
        assertThat(unclaimed.getUnclaimedReturnRequestId()).isEqualTo(request.getId());

        ReturnRequest closed = returnRequestRepository.findById(request.getId()).orElseThrow();
        assertThat(closed.getStatus()).isEqualTo(ReturnRequestStatus.INVALID);
        assertThat(closed.getResolvedAt()).isNotNull();
        assertThat(closed.getResolutionNote())
                .isEqualTo("Quá hạn nhận lại tại điểm ký gửi, món chuyển sang vô thừa nhận.");

        verify(businessNotifications).send(any(Account.class), eq(NotificationType.ORDER_UPDATE),
                eq("Hàng trả đã quá hạn nhận lại"),
                startsWith("Bạn không nhận lại món Áo thun Routine xanh (đơn ORD-B48-1) trước hạn "),
                eq(NotificationTargetType.RETURN_REQUEST), eq(request.getId()));

        // Đơn hiển thị cho web lấy qua đúng câu batch mà GET /inventory dùng
        assertThat(returnRequestRepository.findAllWithOrderByIdIn(List.of(request.getId())))
                .extracting(r -> r.getOrder().getOrderNo()).containsExactly("ORD-B48-1");

        UUID organizationId = UUID.randomUUID();
        when(organizationProfileRepository.findById(organizationId)).thenReturn(Optional.of(
                OrganizationProfile.builder().accountId(organizationId).displayName("Quỹ Áo Ấm")
                        .verificationStatus(VerificationStatus.VERIFIED).build()));
        ConfirmTransferRequest transfer = new ConfirmTransferRequest();
        transfer.setOrganizationId(organizationId);

        var response = unclaimedProducts.confirmTransfer(product.getId(), transfer, moderator);

        assertThat(response.getStatus()).isEqualTo(ProductStatus.DONATED);
        em.flush();
        em.clear();
        assertThat(productRepository.findById(product.getId()).orElseThrow().getDonatedToOrganizationId())
                .isEqualTo(organizationId);
    }

    @Test
    @DisplayName("Ship-back PAID / SHIPPING / DELIVERED hoặc đã nhận tại quầy -> không đổi gì")
    void inProgressShipBackOrPickedUp_untouched() {
        Product paid = persistProduct("HCM-AT-000902", "Áo PAID");
        Product shipping = persistProduct("HCM-AT-000903", "Áo SHIPPING");
        Product delivered = persistProduct("HCM-AT-000904", "Áo DELIVERED");
        Product pickedUp = persistProduct("HCM-AT-000905", "Áo đã nhận");
        List<ReturnRequest> requests = List.of(
                persistInvalidReturn(paid, "ORD-B48-2", ShipBackStatus.PAID, null),
                persistInvalidReturn(shipping, "ORD-B48-3", ShipBackStatus.SHIPPING, null),
                persistInvalidReturn(delivered, "ORD-B48-4", ShipBackStatus.DELIVERED, null),
                persistInvalidReturn(pickedUp, "ORD-B48-5", null, Instant.now().minus(1, ChronoUnit.DAYS)));
        em.flush();
        em.clear();

        autoExpire.expireUncollectedInvalidReturns();
        em.flush();
        em.clear();

        for (Product product : List.of(paid, shipping, delivered, pickedUp)) {
            Product reloaded = productRepository.findById(product.getId()).orElseThrow();
            assertThat(reloaded.getStatus()).isEqualTo(ProductStatus.SOLD);
            assertThat(reloaded.getUnclaimedReason()).isNull();
        }
        for (ReturnRequest request : requests.subList(0, 3)) {
            assertThat(returnRequestRepository.findById(request.getId()).orElseThrow().getResolvedAt()).isNull();
        }
        verify(businessNotifications, never()).send(any(), any(), any(), any(), any(), any());
    }

    private Account persistAccount(String email, Role role) {
        Account account = Account.builder()
                .email(email)
                .passwordHash("x")
                .role(role)
                .emailVerified(true)
                .build();
        em.persist(account);
        return account;
    }

    private Product persistProduct(String sku, String name) {
        ConsignmentForm form = ConsignmentForm.builder()
                .member(seller)
                .warehouse(warehouse)
                .category(category)
                .brand(brand)
                .productName(name)
                .description("mô tả")
                .desiredPrice(new BigDecimal("150000"))
                .bringInDeadline(LocalDate.now())
                .build();
        em.persist(form);

        ConsignmentReceipt receipt = ConsignmentReceipt.builder()
                .receiptNo("KG-2026-" + sku)
                .consignmentForm(form)
                .member(seller)
                .moderator(moderator)
                .warehouse(warehouse)
                .conditionNote("Còn 90%")
                .agreedPrice(new BigDecimal("150000"))
                .floorPrice(new BigDecimal("100000"))
                .termLengthDays(30)
                .maxRenewals(2)
                .freeWithdrawalWindowDays(7)
                .commissionRateTerm1(new BigDecimal("0.10"))
                .commissionRateTerm2(new BigDecimal("0.15"))
                .commissionRateTerm3(new BigDecimal("0.20"))
                .withdrawalFee(new BigDecimal("20000"))
                .degradedCompensationRate(new BigDecimal("0.50"))
                .confirmedAt(Instant.now().minus(20, ChronoUnit.DAYS))
                .build();
        em.persist(receipt);

        Product product = Product.builder()
                .id(sku)
                .consignmentReceipt(receipt)
                .member(seller)
                .warehouse(warehouse)
                .category(category)
                .brand(brand)
                .name(name)
                .conditionNote("Còn 90%")
                .currentPrice(new BigDecimal("150000"))
                .status(ProductStatus.SOLD)
                .currentTerm((short) 1)
                .termStartedAt(Instant.now().minus(20, ChronoUnit.DAYS))
                .build();
        em.persist(product);
        return product;
    }

    private ReturnRequest persistInvalidReturn(Product product, String orderNo, ShipBackStatus shipBackStatus,
                                               Instant pickedUpAt) {
        ShippingAddress address = ShippingAddress.builder()
                .member(buyer)
                .recipientName("Người mua")
                .phone("0912345678")
                .addressDetail("12 Nguyễn Trãi")
                .wardName("Bến Nghé")
                .provinceName("TP.HCM")
                .isDefault(true)
                .build();
        em.persist(address);

        Instant orderedAt = Instant.now().minus(10, ChronoUnit.DAYS);
        Order order = Order.builder()
                .orderNo(orderNo)
                .buyer(buyer)
                .warehouse(warehouse)
                .shippingAddress(address)
                .subtotal(new BigDecimal("150000"))
                .shippingFee(new BigDecimal("25000"))
                .totalAmount(new BigDecimal("175000"))
                .paymentMethod(OrderPaymentMethod.WALLET)
                .status(OrderStatus.COMPLETED)
                .paymentDeadline(orderedAt.plusSeconds(900))
                .createdAt(orderedAt)
                .updatedAt(orderedAt)
                .build();
        em.persist(order);

        em.persist(OrderItem.builder()
                .order(order)
                .product(product)
                .priceAtOrder(new BigDecimal("150000"))
                .commissionRateApplied(new BigDecimal("0.10"))
                .taxRateApplied(BigDecimal.ZERO)
                .termApplied((short) 1)
                .build());

        ReturnRequest request = ReturnRequest.builder()
                .order(order)
                .reason("Không vừa")
                .status(ReturnRequestStatus.INVALID)
                .handoverDeadline(orderedAt.plus(2, ChronoUnit.DAYS))
                .invalidReturnChoice(shipBackStatus == null ? InvalidReturnChoice.WAREHOUSE_PICKUP
                        : InvalidReturnChoice.SHIP_BACK)
                .shipBackStatus(shipBackStatus)
                .pickupDeadline(Instant.now().minus(1, ChronoUnit.HOURS))
                .pickedUpAt(pickedUpAt)
                .resolvedAt(pickedUpAt)
                .createdAt(orderedAt.plus(1, ChronoUnit.DAYS))
                .build();
        em.persist(request);
        return request;
    }
}
