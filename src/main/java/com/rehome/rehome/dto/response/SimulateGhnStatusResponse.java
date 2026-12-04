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
    private String orderId;
    private String orderNo;
    /** Trạng thái đơn sau khi xử lý (SHIPPING, DELIVERED...). */
    private String status;
    /** Mã GHN vừa giả lập. */
    private String ghnStatus;
    /** Nhãn tiếng Việt đã ghi vào hành trình vận chuyển. */
    private String ghnStatusLabel;
    private Instant handedOverAt;
    private Instant deliveredAt;
    private Instant autoCompleteDeadline;
    private Instant returnDeadline;
}
