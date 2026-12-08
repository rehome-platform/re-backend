package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.WalletTransactionType;
import com.rehome.rehome.entity.enums.WalletType;
import com.rehome.rehome.entity.marketplace.DegradedItemCase;
import com.rehome.rehome.entity.marketplace.PlatformFund;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.Wallet;
import com.rehome.rehome.entity.marketplace.WalletTransaction;
import com.rehome.rehome.repository.PlatformFundRepository;
import com.rehome.rehome.repository.WalletRepository;
import com.rehome.rehome.repository.WalletTransactionRepository;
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

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DegradedCompensationServiceImplTest {

    @Mock WalletRepository walletRepository;
    @Mock WalletTransactionRepository walletTransactionRepository;
    @Mock PlatformFundRepository platformFundRepository;

    @InjectMocks
    DegradedCompensationServiceImpl service;

    Account seller;
    DegradedItemCase degradedCase;
    PlatformFund fund;

    @BeforeEach
    void setup() {
        seller = Account.builder().id(UUID.randomUUID()).build();
        Product product = Product.builder().id("Q7-AK-000845").member(seller).build();
        degradedCase = DegradedItemCase.builder().id(UUID.randomUUID()).product(product)
                .compensationAmount(new BigDecimal("270000")).build();
        fund = PlatformFund.builder().id(UUID.randomUUID()).balance(new BigDecimal("1000000")).build();
        when(platformFundRepository.findTopByOrderByIdAsc()).thenReturn(Optional.of(fund));
    }

    @Test
    @DisplayName("cộng ví người ký gửi (khoá ví), tạo DEGRADED_COMPENSATION kèm đối ứng âm trên quỹ ReHome")
    void payout_creditsSellerAndDebitsPlatformFund() {
        Wallet wallet = Wallet.builder().id(UUID.randomUUID()).member(seller)
                .balance(new BigDecimal("100000")).build();
        when(walletRepository.findByMemberIdForUpdate(seller.getId())).thenReturn(Optional.of(wallet));

        service.payout(degradedCase, new BigDecimal("270000"));

        assertThat(wallet.getBalance()).isEqualByComparingTo("370000");
        verify(walletRepository).save(wallet);
        verify(walletRepository, never()).findByMember_Id(any());
        assertThat(fund.getBalance()).isEqualByComparingTo("730000");
        verify(platformFundRepository).save(fund);

        ArgumentCaptor<WalletTransaction> captor = ArgumentCaptor.forClass(WalletTransaction.class);
        verify(walletTransactionRepository, times(2)).save(captor.capture());

        WalletTransaction memberTx = captor.getAllValues().get(0);
        assertThat(memberTx.getWalletType()).isEqualTo(WalletType.MEMBER);
        assertThat(memberTx.getWalletId()).isEqualTo(wallet.getId());
        assertThat(memberTx.getType()).isEqualTo(WalletTransactionType.DEGRADED_COMPENSATION);
        assertThat(memberTx.getAmount()).isEqualByComparingTo("270000");
        assertThat(memberTx.getBalanceAfter()).isEqualByComparingTo("370000");
        assertThat(memberTx.getRelatedDegradedItemCase()).isEqualTo(degradedCase);

        WalletTransaction platformTx = captor.getAllValues().get(1);
        assertThat(platformTx.getWalletType()).isEqualTo(WalletType.PLATFORM);
        assertThat(platformTx.getType()).isEqualTo(WalletTransactionType.DEGRADED_COMPENSATION);
        assertThat(platformTx.getAmount()).isEqualByComparingTo("-270000");
        assertThat(platformTx.getBalanceAfter()).isEqualByComparingTo("730000");
        assertThat(platformTx.getCounterpartTransaction()).isEqualTo(memberTx);
        assertThat(platformTx.getRelatedDegradedItemCase()).isEqualTo(degradedCase);
    }

    @Test
    @DisplayName("người ký gửi chưa có ví -> tạo ví mới với số dư = tiền đền")
    void payout_createsWalletWhenMissing() {
        when(walletRepository.findByMemberIdForUpdate(seller.getId())).thenReturn(Optional.empty());

        service.payout(degradedCase, new BigDecimal("270000"));

        ArgumentCaptor<Wallet> captor = ArgumentCaptor.forClass(Wallet.class);
        verify(walletRepository).save(captor.capture());
        assertThat(captor.getValue().getMember()).isEqualTo(seller);
        assertThat(captor.getValue().getBalance()).isEqualByComparingTo("270000");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(delimiter = '|', value = {
            "FULL_COMPENSATION      | Đền bù hàng xuống cấp - sản phẩm Q7-AK-000845",
            "PARTIAL_WITH_ITEM_BACK | Đền bù một phần hàng xuống cấp - sản phẩm Q7-AK-000845",
            "UNCLAIMED              | Đền bù 100% hàng xuống cấp (quá hạn chọn phương án) - sản phẩm Q7-AK-000845"
    })
    @DisplayName("B56: ghi chú giao dịch đền bù theo phương án, cả dòng MEMBER và dòng đối ứng PLATFORM")
    void payout_noteDependsOnChoice(com.rehome.rehome.entity.enums.DegradedItemChoice choice, String expectedNote) {
        degradedCase.setChoice(choice);
        when(walletRepository.findByMemberIdForUpdate(seller.getId())).thenReturn(Optional.empty());

        service.payout(degradedCase, new BigDecimal("135000"));

        ArgumentCaptor<WalletTransaction> captor = ArgumentCaptor.forClass(WalletTransaction.class);
        verify(walletTransactionRepository, times(2)).save(captor.capture());
        assertThat(captor.getAllValues()).extracting(WalletTransaction::getNote)
                .containsExactly(expectedNote, expectedNote);
    }
}
