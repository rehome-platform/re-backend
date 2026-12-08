package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.DegradedItemChoice;
import com.rehome.rehome.entity.enums.TransactionStatus;
import com.rehome.rehome.entity.enums.WalletTransactionType;
import com.rehome.rehome.entity.enums.WalletType;
import com.rehome.rehome.entity.marketplace.DegradedItemCase;
import com.rehome.rehome.entity.marketplace.PlatformFund;
import com.rehome.rehome.entity.marketplace.Wallet;
import com.rehome.rehome.entity.marketplace.WalletTransaction;
import com.rehome.rehome.repository.PlatformFundRepository;
import com.rehome.rehome.repository.WalletRepository;
import com.rehome.rehome.repository.WalletTransactionRepository;
import com.rehome.rehome.service.DegradedCompensationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Year;
import java.time.ZoneOffset;

@Service
@RequiredArgsConstructor
public class DegradedCompensationServiceImpl implements DegradedCompensationService {

    private final WalletRepository walletRepository;
    private final WalletTransactionRepository walletTransactionRepository;
    private final PlatformFundRepository platformFundRepository;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void payout(DegradedItemCase degradedCase, BigDecimal amount) {
        Account seller = degradedCase.getProduct().getMember();
        // Khoá ví như mọi luồng cộng/trừ ví khác, tránh lost update khi Member đang thanh toán.
        Wallet wallet = walletRepository.findByMemberIdForUpdate(seller.getId())
                .orElseGet(() -> Wallet.builder().member(seller).build());
        wallet.setBalance(wallet.getBalance().add(amount));
        walletRepository.save(wallet);

        WalletTransaction compensationTransaction = WalletTransaction.builder()
                .transactionNo(generateTransactionNo())
                .walletType(WalletType.MEMBER)
                .walletId(wallet.getId())
                .type(WalletTransactionType.DEGRADED_COMPENSATION)
                .amount(amount)
                .balanceAfter(wallet.getBalance())
                .relatedDegradedItemCase(degradedCase)
                .status(TransactionStatus.SUCCESS)
                .note(compensationNote(degradedCase))
                .build();
        walletTransactionRepository.save(compensationTransaction);
        recordPlatformCounterpart(compensationTransaction);
    }

    /**
     * Ghi chú theo phương án của ca (choice đã được gán trước khi gọi payout). Giữ đuôi
     * " - sản phẩm <mã>" giống nhau ở mọi phương án vì app cũ đang tách mã món từ đó.
     */
    static String compensationNote(DegradedItemCase degradedCase) {
        String suffix = " - sản phẩm " + degradedCase.getProduct().getId();
        DegradedItemChoice choice = degradedCase.getChoice();
        if (choice == DegradedItemChoice.PARTIAL_WITH_ITEM_BACK) {
            return "Đền bù một phần hàng xuống cấp" + suffix;
        }
        if (choice == DegradedItemChoice.UNCLAIMED) {
            return "Đền bù 100% hàng xuống cấp (quá hạn chọn phương án)" + suffix;
        }
        return "Đền bù hàng xuống cấp" + suffix;
    }

    private void recordPlatformCounterpart(WalletTransaction memberTransaction) {
        PlatformFund fund = platformFundRepository.findTopByOrderByIdAsc()
                .orElseGet(() -> PlatformFund.builder().build());
        BigDecimal counterpartAmount = memberTransaction.getAmount().negate();
        fund.setBalance(fund.getBalance().add(counterpartAmount));
        platformFundRepository.save(fund);

        WalletTransaction platformTransaction = WalletTransaction.builder()
                .transactionNo(generateTransactionNo())
                .walletType(WalletType.PLATFORM)
                .walletId(fund.getId())
                .type(memberTransaction.getType())
                .amount(counterpartAmount)
                .balanceAfter(fund.getBalance())
                .relatedDegradedItemCase(memberTransaction.getRelatedDegradedItemCase())
                .counterpartTransaction(memberTransaction)
                .status(TransactionStatus.SUCCESS)
                .note(memberTransaction.getNote())
                .build();
        walletTransactionRepository.save(platformTransaction);
    }

    private String generateTransactionNo() {
        String prefix = "WT-" + Year.now(ZoneOffset.UTC).getValue() + "-";
        long seq = walletTransactionRepository.countByTransactionNoStartingWith(prefix) + 1;
        return prefix + String.format("%06d", seq);
    }
}
