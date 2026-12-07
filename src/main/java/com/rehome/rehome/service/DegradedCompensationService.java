package com.rehome.rehome.service;

import com.rehome.rehome.entity.marketplace.DegradedItemCase;

import java.math.BigDecimal;

/**
 * Chi tiền đền bù hàng xuống cấp vào ví người ký gửi (bút toán DEGRADED_COMPENSATION) kèm
 * bút toán đối ứng âm trên quỹ ReHome. Dùng chung cho Member tự chọn phương án
 * ({@code DegradedItemCaseService.decide}) và job quá hạn tự đền 100%.
 * Phải được gọi trong transaction của nơi gọi.
 */
public interface DegradedCompensationService {

    void payout(DegradedItemCase degradedCase, BigDecimal amount);
}
