package com.rehome.rehome.service;

import com.rehome.rehome.dto.response.SimulateGhnStatusResponse;

import java.util.UUID;

/**
 * Giả lập webhook GHN cho buổi demo: môi trường test của GHN không có shipper thật nên
 * trạng thái vận đơn không tự chạy. Chỉ tồn tại khi bật {@code app.demo.ghn-simulator-enabled}.
 */
public interface GhnSimulatorService {

    /** Đơn mua (kho → người mua): picked | delivering | delivered. */
    SimulateGhnStatusResponse simulate(String moderatorEmail, UUID orderId, String ghnStatus);

    /** Hàng trả (người mua → kho), theo mã thu hồi: picked | delivered. */
    SimulateGhnStatusResponse simulateReturnPickup(String moderatorEmail, UUID returnRequestId, String ghnStatus);

    /** Gửi lại hàng trả không hợp lệ (kho → người mua): delivered | returned. */
    SimulateGhnStatusResponse simulateReturnShipBack(String moderatorEmail, UUID returnRequestId, String ghnStatus);
}
