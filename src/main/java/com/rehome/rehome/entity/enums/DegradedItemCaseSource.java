package com.rehome.rehome.entity.enums;

/** Nguồn gốc ca hàng xuống cấp, quyết định cách tính tiền đền. */
public enum DegradedItemCaseSource {
    /** Hỏng khi người mua trả hàng về: đền theo giá lúc đặt và hoa hồng đã áp dụng cho đơn. */
    RETURN_SHIPPING,
    /** Hỏng khi bảo quản ở kho (món đang bán): đền theo giá hiện tại và hoa hồng kỳ hiện tại. */
    STORAGE
}
