package com.rehome.rehome.repository;

import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.enums.TryOnSlot;
import com.rehome.rehome.entity.marketplace.Brand;
import com.rehome.rehome.entity.marketplace.Category;
import com.rehome.rehome.entity.marketplace.ConsignmentForm;
import com.rehome.rehome.entity.marketplace.ConsignmentReceipt;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Real SQL test for the two queries that feed EndOfTermLifecycleServiceImpl.advanceTerms:
 * they must return every ON_SALE, not-yet-final-term product whose term may have ended, and skip the rest.
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
class TermAdvanceCandidateQueryTest {

    @Autowired EntityManager em;
    @Autowired ProductRepository productRepository;

    Account seller;
    Account moderator;
    Warehouse warehouse;
    Category category;
    Brand brand;
    Instant now;

    @BeforeEach
    void setup() {
        now = Instant.now();
        seller = persistAccount("seller@example.com");
        moderator = persistAccount("moderator@example.com");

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

        persistProduct("DUE-30", 30, (short) 1, ProductStatus.ON_SALE, now.minus(31, ChronoUnit.DAYS));
        persistProduct("NOT-DUE-30", 30, (short) 1, ProductStatus.ON_SALE, now.minus(10, ChronoUnit.DAYS));
        persistProduct("IN-SLACK-30", 30, (short) 2, ProductStatus.ON_SALE,
                now.minus(30, ChronoUnit.DAYS).plus(30, ChronoUnit.MINUTES));
        persistProduct("DUE-45", 45, (short) 1, ProductStatus.ON_SALE, now.minus(46, ChronoUnit.DAYS));
        persistProduct("NOT-DUE-45", 45, (short) 1, ProductStatus.ON_SALE, now.minus(40, ChronoUnit.DAYS));
        persistProduct("FINAL-TERM", 30, (short) 3, ProductStatus.ON_SALE, now.minus(31, ChronoUnit.DAYS));
        persistProduct("OFF-SALE", 30, (short) 1, ProductStatus.WAREHOUSE, now.minus(31, ChronoUnit.DAYS));
        persistProduct("OFF-SALE-60", 60, (short) 1, ProductStatus.WAREHOUSE, now.minus(61, ChronoUnit.DAYS));

        em.flush();
        em.clear();
    }

    @Test
    void termLengths_onlyFromOnSaleProductsNotYetInFinalTerm() {
        assertThat(productRepository.findTermLengthsOfOnSaleNotYetFinalTerm()).containsExactlyInAnyOrder(30, 45);
    }

    @Test
    void candidates_matchTermLengthAndStartCutoff_withSlack() {
        Instant cutoff30 = now.minus(30, ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS);
        Instant cutoff45 = now.minus(45, ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS);

        assertThat(productRepository.findOnSaleNotYetFinalTermStartedBy(30, cutoff30))
                .extracting(Product::getId)
                .containsExactlyInAnyOrder("DUE-30", "IN-SLACK-30");
        assertThat(productRepository.findOnSaleNotYetFinalTermStartedBy(45, cutoff45))
                .extracting(Product::getId)
                .containsExactly("DUE-45");
    }

    @Test
    void candidates_fetchReceiptInSameQuery() {
        var statistics = em.getEntityManagerFactory().unwrap(org.hibernate.SessionFactory.class).getStatistics();
        statistics.clear();

        var candidates = productRepository.findOnSaleNotYetFinalTermStartedBy(
                30, now.minus(30, ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS));
        long afterQuery = statistics.getPrepareStatementCount();
        candidates.forEach(p -> assertThat(p.getConsignmentReceipt().getTermLengthDays()).isEqualTo(30));

        assertThat(statistics.getPrepareStatementCount()).isEqualTo(afterQuery);
    }

    private Account persistAccount(String email) {
        Account account = Account.builder()
                .email(email)
                .passwordHash("x")
                .role(Role.MEMBER)
                .emailVerified(true)
                .build();
        em.persist(account);
        return account;
    }

    private void persistProduct(String sku, int termLengthDays, short currentTerm, ProductStatus status,
                                Instant termStartedAt) {
        ConsignmentForm form = ConsignmentForm.builder()
                .member(seller)
                .warehouse(warehouse)
                .category(category)
                .brand(brand)
                .productName(sku)
                .description("mô tả")
                .desiredPrice(new BigDecimal("200000"))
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
                .agreedPrice(new BigDecimal("200000"))
                .floorPrice(new BigDecimal("100000"))
                .termLengthDays(termLengthDays)
                .maxRenewals(2)
                .freeWithdrawalWindowDays(7)
                .commissionRateTerm1(new BigDecimal("0.10"))
                .commissionRateTerm2(new BigDecimal("0.15"))
                .commissionRateTerm3(new BigDecimal("0.20"))
                .withdrawalFee(new BigDecimal("20000"))
                .degradedCompensationRate(new BigDecimal("0.50"))
                .confirmedAt(Instant.now())
                .build();
        em.persist(receipt);

        Product product = Product.builder()
                .id(sku)
                .consignmentReceipt(receipt)
                .member(seller)
                .warehouse(warehouse)
                .category(category)
                .brand(brand)
                .name(sku)
                .conditionNote("Còn 90%")
                .currentPrice(new BigDecimal("200000"))
                .status(status)
                .currentTerm(currentTerm)
                .termStartedAt(termStartedAt)
                .build();
        em.persist(product);
    }
}
