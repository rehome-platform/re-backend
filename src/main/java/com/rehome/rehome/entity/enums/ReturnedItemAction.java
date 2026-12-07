package com.rehome.rehome.entity.enums;

/**
 * Cách xử lý món trả hợp lệ (apply-item-action). API chỉ nhận RELIST và DEGRADED;
 * RETURN_TO_SELLER/DISCARD chỉ còn để đọc các yêu cầu cũ đã lưu (và quầy giao nốt các ca
 * RETURN_TO_SELLER đang chờ), không tạo mới.
 */
public enum ReturnedItemAction {
    RELIST,
    /** @deprecated chỉ còn trong dữ liệu cũ; API trả 400. */
    @Deprecated
    RETURN_TO_SELLER,
    /** @deprecated chỉ còn trong dữ liệu cũ; API trả 400. */
    @Deprecated
    DISCARD,
    /** Hàng hỏng khi trả về: mở ca xuống cấp nguồn RETURN_SHIPPING. */
    DEGRADED
}
