package com.rehome.rehome.repository;

import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.DegradedItemCaseSource;
import com.rehome.rehome.entity.enums.DegradedItemChoice;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.enums.TryOnSlot;
import com.rehome.rehome.entity.marketplace.Brand;
import com.rehome.rehome.entity.marketplace.Category;
import com.rehome.rehome.entity.marketplace.ConsignmentForm;
import com.rehome.rehome.entity.marketplace.ConsignmentReceipt;
import com.rehome.rehome.entity.marketplace.DegradedItemCase;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.Warehouse;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Real SQL cho các query ca hàng xuống cấp dùng ở "Hàng của tôi", quầy và scheduler (B49/B51). */
@DataJpaTest
class DegradedItemCaseQueryTest {

    @Autowired EntityManager em;
    @Autowired DegradedItemCaseRepository repository;

    Account seller;
    Account moderator;
    Warehouse warehouse;
    Category category;
    Brand brand;
    Instant now;

    @BeforeEach
    void setup() {
        now = Instant.now();
        seller = persistAccount("seller@example.com", Role.MEMBER);
        moderator = persistAccount("mod@example.com", Role.MODERATOR);

        warehouse = new Warehouse();
        warehouse.setName("Kho Quận 7");
        warehouse.setAddress("1 Nguyễn Văn Linh");
        warehouse.setWardName("Tân Phú");
        warehouse.setProvinceName("TP.HCM");
        warehouse.setLatitude(new BigDecimal("10.7300000"));
        warehouse.setLongitude(new BigDecimal("106.7200000"));
        warehouse.setOpeningHours("8h-17h");
        em.persist(warehouse);

        category = new Category();
        category.setName("Áo khoác");
        category.setTryonSlot(TryOnSlot.TOP);
        em.persist(category);

        brand = new Brand();
        brand.setName("Nike");
        em.persist(brand);
        em.flush();
    }

    private Account persistAccount(String email, Role role) {
        Account account = Account.builder().email(email).passwordHash("x").role(role).emailVerified(true).build();
        em.persist(account);
        return account;
    }

    private Product persistProduct(String sku, ProductStatus status) {
        ConsignmentForm form = ConsignmentForm.builder()
                .member(seller).warehouse(warehouse).category(category).brand(brand)
                .productName(sku).description("mô tả").desiredPrice(new BigDecimal("200000"))
                .bringInDeadline(LocalDate.now()).build();
        em.persist(form);
        ConsignmentReceipt receipt = ConsignmentReceipt.builder()
                .receiptNo("KG-2026-" + sku).consignmentForm(form).member(seller).moderator(moderator)
                .warehouse(warehouse).conditionNote("Còn 90%")
                .agreedPrice(new BigDecimal("200000")).floorPrice(new BigDecimal("100000"))
                .termLengthDays(30).maxRenewals(2).freeWithdrawalWindowDays(7)
                .commissionRateTerm1(new BigDecimal("0.10")).commissionRateTerm2(new BigDecimal("0.15"))
                .commissionRateTerm3(new BigDecimal("0.20")).withdrawalFee(new BigDecimal("20000"))
                .degradedCompensationRate(new BigDecimal("0.50")).confirmedAt(now).build();
        em.persist(receipt);
        Product product = Product.builder()
                .id(sku).consignmentReceipt(receipt).member(seller).warehouse(warehouse)
                .category(category).brand(brand).name(sku).conditionNote("Còn 90%")
                .currentPrice(new BigDecimal("200000")).status(status)
                .currentTerm((short) 1).termStartedAt(now).build();
        em.persist(product);
        return product;
    }

    private DegradedItemCase persistCase(Product product, DegradedItemChoice choice) {
        DegradedItemCase c = DegradedItemCase.builder()
                .product(product).moderator(moderator).source(DegradedItemCaseSource.STORAGE)
                .compensationAmount(new BigDecimal("180000.00")).choice(choice)
                .decisionDeadline(now.plus(30, ChronoUnit.DAYS))
                .photos(List.of("https://cdn/1.jpg", "https://cdn/2.jpg")).notes("Rách")
                .build();
        if (choice != null) {
            c.setDecidedAt(now.minus(8, ChronoUnit.DAYS));
            c.setPaidAmount(new BigDecimal("90000.00"));
        }
        em.persist(c);
        return c;
    }

    @Test
    void findOpenByProductIds_keepsExpiredPartialCase_soAppStillSeesPaidAmount() {
        Product product = persistProduct("EXPIRED-PARTIAL", ProductStatus.UNCLAIMED);
        DegradedItemCase c = persistCase(product, DegradedItemChoice.PARTIAL_WITH_ITEM_BACK);
        c.setPickupDeadline(now.minus(1, ChronoUnit.DAYS));
        c.setPickupExpiredAt(now);
        em.flush();
        em.clear();

        List<DegradedItemCase> open = repository.findOpenByProductIds(List.of(product.getId()));

        assertThat(open).extracting(DegradedItemCase::getId).containsExactly(c.getId());
        assertThat(open.get(0).getPaidAmount()).isEqualByComparingTo("90000");
        // ...nhưng không còn tính là ca "đang mở" (không chặn, không hiện ở quầy)
        assertThat(repository.existsOpenByProductId(product.getId())).isFalse();
        assertThat(repository.findPendingPickupByMemberId(seller.getId())).isEmpty();
        assertThat(repository.findPickupOverdue(now)).isEmpty();
    }

    @Test
    void findOpenByProductIds_includesUnclaimedAutoCompensatedCase_excludesFinishedOnes() {
        Product unclaimed = persistProduct("AUTO-100", ProductStatus.UNCLAIMED);
        DegradedItemCase auto = persistCase(unclaimed, DegradedItemChoice.UNCLAIMED);
        Product full = persistProduct("FULL", ProductStatus.PLATFORM_OWNED);
        persistCase(full, DegradedItemChoice.FULL_COMPENSATION);
        Product pickedUp = persistProduct("PICKED", ProductStatus.WITHDRAWN);
        DegradedItemCase picked = persistCase(pickedUp, DegradedItemChoice.PARTIAL_WITH_ITEM_BACK);
        picked.setPickedUpAt(now);
        em.flush();

        assertThat(repository.findOpenByProductIds(List.of(unclaimed.getId(), full.getId(), pickedUp.getId())))
                .extracting(DegradedItemCase::getId).containsExactly(auto.getId());
    }

    @Test
    void pickupQueries_reminderWindowAndOverdue() {
        Product soon = persistProduct("PICKUP-SOON", ProductStatus.WITHDRAWN);
        DegradedItemCase dueSoon = persistCase(soon, DegradedItemChoice.PARTIAL_WITH_ITEM_BACK);
        dueSoon.setPickupDeadline(now.plus(12, ChronoUnit.HOURS));
        Product late = persistProduct("PICKUP-LATE", ProductStatus.WITHDRAWN);
        DegradedItemCase overdue = persistCase(late, DegradedItemChoice.PARTIAL_WITH_ITEM_BACK);
        overdue.setPickupDeadline(now.minus(1, ChronoUnit.HOURS));
        Product legacy = persistProduct("PICKUP-LEGACY", ProductStatus.WITHDRAWN);
        persistCase(legacy, DegradedItemChoice.PARTIAL_WITH_ITEM_BACK); // pickupDeadline null: ca cũ, không hết hạn
        em.flush();

        assertThat(repository.findPickupDueForReminder(now, now.plus(1, ChronoUnit.DAYS)))
                .extracting(DegradedItemCase::getId).containsExactly(dueSoon.getId());
        assertThat(repository.findPickupOverdue(now))
                .extracting(DegradedItemCase::getId).containsExactly(overdue.getId());
        assertThat(repository.existsOpenByProductId(soon.getId())).isTrue();

        dueSoon.setPickupReminderSentAt(now);
        em.flush();
        assertThat(repository.findPickupDueForReminder(now, now.plus(1, ChronoUnit.DAYS))).isEmpty();
    }

    @Test
    void existsOpenByProductId_trueWhileWaitingForDecision() {
        Product product = persistProduct("PENDING", ProductStatus.WAREHOUSE);
        persistCase(product, null);
        em.flush();

        assertThat(repository.existsOpenByProductId(product.getId())).isTrue();
    }
}
