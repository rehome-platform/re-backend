package com.rehome.rehome.util;

import java.util.Locale;
import java.util.Map;

/**
 * Chữ tiếng Việt cho mã trạng thái GHN (ready_to_pick, picked, delivering, delivered...).
 * Dùng khi webhook GHN không kèm Reason/Description, để màn "Theo dõi đơn" của người mua
 * không hiện nguyên mã tiếng Anh. Ba nhãn picked / delivering / delivered khớp
 * TRACKING_EVENT_LABEL của app mobile.
 */
public final class GhnStatusLabels {

    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("ready_to_pick", "Chờ GHN đến lấy hàng"),
            Map.entry("picking", "Shipper đang đến lấy hàng"),
            Map.entry("money_collect_picking", "Shipper đang làm việc với điểm gửi"),
            Map.entry("picked", "GHN đã lấy hàng"),
            Map.entry("storing", "Hàng đã nhập kho GHN"),
            Map.entry("transporting", "Đang luân chuyển hàng"),
            Map.entry("sorting", "Đang phân loại hàng"),
            Map.entry("delivering", "Đang giao đến bạn"),
            Map.entry("money_collect_delivering", "Shipper đang làm việc với người nhận"),
            Map.entry("delivered", "Giao thành công"),
            Map.entry("delivery_fail", "Giao không thành công"),
            Map.entry("waiting_to_return", "Đang chờ giao lại"),
            Map.entry("return", "Chờ trả hàng về điểm gửi"),
            Map.entry("return_transporting", "Đang luân chuyển hàng trả"),
            Map.entry("return_sorting", "Đang phân loại hàng trả"),
            Map.entry("returning", "Đang trả hàng về điểm gửi"),
            Map.entry("return_fail", "Trả hàng không thành công"),
            Map.entry("returned", "Đã trả hàng về điểm gửi"),
            Map.entry("cancel", "Đơn vận chuyển đã bị huỷ"),
            Map.entry("exception", "Đơn vận chuyển gặp sự cố"),
            Map.entry("damage", "Hàng bị hư hỏng khi vận chuyển"),
            Map.entry("lost", "Hàng bị thất lạc"));

    private GhnStatusLabels() {
    }

    /** Nhãn tiếng Việt của mã GHN, hoặc {@code null} nếu mã trống / chưa biết. */
    public static String of(String ghnStatus) {
        if (ghnStatus == null) {
            return null;
        }
        return LABELS.get(ghnStatus.trim().toLowerCase(Locale.ROOT));
    }
}
