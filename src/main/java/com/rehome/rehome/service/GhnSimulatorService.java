package com.rehome.rehome.service;

import com.rehome.rehome.dto.response.SimulateGhnStatusResponse;

import java.util.UUID;

/**
 * Giả lập webhook GHN cho buổi demo: môi trường test của GHN không có shipper thật nên
 * trạng thái vận đơn không tự chạy. Chỉ tồn tại khi bật {@code app.demo.ghn-simulator-enabled}.
 */
public interface GhnSimulatorService {

    SimulateGhnStatusResponse simulate(String moderatorEmail, UUID orderId, String ghnStatus);
}
