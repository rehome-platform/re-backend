package com.rehome.rehome.component;

import com.rehome.rehome.entity.enums.DegradedItemCaseSource;
import com.rehome.rehome.entity.marketplace.ConsignmentReceipt;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.Product;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Nơi duy nhất tính tiền đền 100% (compensationAmount) của ca hàng xuống cấp:
 * <ul>
 *   <li>RETURN_SHIPPING: priceAtOrder − priceAtOrder × commissionRateApplied (đúng số người ký gửi
 *       lẽ ra nhận nếu đơn không bị trả)</li>
 *   <li>STORAGE: currentPrice − currentPrice × hoa hồng của kỳ hiện tại</li>
 * </ul>
 * Đền một phần = compensationAmount × degradedCompensationRate (snapshot trên biên nhận), tính lúc chọn.
 */
public final class DegradedCompensationCalculator {

    private DegradedCompensationCalculator() {
    }

    /**
     * @param orderItem bắt buộc với RETURN_SHIPPING, bỏ qua với STORAGE
     */
    public static BigDecimal compensationAmount(DegradedItemCaseSource source, Product product, OrderItem orderItem) {
        if (source == DegradedItemCaseSource.RETURN_SHIPPING) {
            if (orderItem == null) {
                throw new IllegalStateException("Ca RETURN_SHIPPING cần món trong đơn để tính tiền đền.");
            }
            return netOfCommission(orderItem.getPriceAtOrder(), orderItem.getCommissionRateApplied());
        }
        return netOfCommission(product.getCurrentPrice(), commissionRateForCurrentTerm(product));
    }

    private static BigDecimal netOfCommission(BigDecimal price, BigDecimal commissionRate) {
        return price.subtract(price.multiply(commissionRate)).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal commissionRateForCurrentTerm(Product product) {
        ConsignmentReceipt receipt = product.getConsignmentReceipt();
        short term = product.getCurrentTerm() == null ? 1 : product.getCurrentTerm();
        return switch (term) {
            case 1 -> receipt.getCommissionRateTerm1();
            case 2 -> receipt.getCommissionRateTerm2();
            default -> receipt.getCommissionRateTerm3();
        };
    }
}
