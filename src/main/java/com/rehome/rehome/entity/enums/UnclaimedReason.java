package com.rehome.rehome.entity.enums;

// Vì sao một món thành vô thừa nhận (ProductStatus.UNCLAIMED). Ghi lúc chuyển trạng thái, để web phân biệt nguồn.
public enum UnclaimedReason {
    // Hết kỳ ký gửi: quá hạn quyết định cuối kỳ, hoặc chọn lấy về mà quá hạn không đến nhận
    END_OF_TERM,
    // Hàng xuống cấp: quá hạn mà người ký gửi không chọn phương án đền bù
    DEGRADED_NO_DECISION,
    // Hàng trả bị kết luận không hợp lệ, người mua không nhận lại trước pickupDeadline
    INVALID_RETURN_NOT_COLLECTED,
    // Hàng xuống cấp: chọn đền một phần + nhận lại món nhưng quá pickupDeadline không đến lấy.
    // Tiền đền một phần đã trả vẫn giữ nguyên.
    DEGRADED_NOT_PICKED_UP
}
