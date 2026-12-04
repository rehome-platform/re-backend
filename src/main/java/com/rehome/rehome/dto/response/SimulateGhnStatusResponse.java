package com.rehome.rehome.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SimulateGhnStatusResponse {
    /** Chỉ có khi giả lập chiều trả hàng. */
    private String returnRequestId;
    private String orderId;
    private String orderNo;
    /** Trạng thái sau khi xử lý: của đơn (SHIPPING, DELIVERED...) hoặc của yêu cầu trả hàng (SHIPPED_BACK, INSPECTING, INVALID...). */
    private String status;
    /** Chỉ có khi giả lập gửi lại hàng trả không hợp lệ (SHIPPING, DELIVERED, FAILED). */
    private String shipBackStatus;
    /** Mã GHN vừa giả lập. */
    private String ghnStatus;
    /** Nhãn tiếng Việt đã ghi vào hành trình vận chuyển. */
    private String ghnStatusLabel;
    private Instant handedOverAt;
    private Instant deliveredAt;
    private Instant autoCompleteDeadline;
    private Instant returnDeadline;
}
