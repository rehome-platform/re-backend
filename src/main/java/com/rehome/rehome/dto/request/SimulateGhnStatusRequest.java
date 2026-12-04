package com.rehome.rehome.dto.request;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Body của API giả lập GHN: mã trạng thái GHN muốn "bắn" vào đơn (picked | delivering | delivered). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SimulateGhnStatusRequest {
    private String status;
}
