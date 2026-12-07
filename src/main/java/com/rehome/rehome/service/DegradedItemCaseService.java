package com.rehome.rehome.service;

import com.rehome.rehome.dto.request.DecideDegradedItemCaseRequest;
import com.rehome.rehome.dto.request.OpenDegradedItemCaseRequest;
import com.rehome.rehome.dto.response.DegradedItemCaseDetailResponse;
import com.rehome.rehome.dto.response.DegradedItemCaseResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.marketplace.DegradedItemCase;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.ReturnRequest;

import java.util.List;
import java.util.UUID;

public interface DegradedItemCaseService {

    /** Ca STORAGE: hỏng khi bảo quản, chỉ cho món ON_SALE. */
    DegradedItemCaseDetailResponse open(Account moderator, OpenDegradedItemCaseRequest request);

    /**
     * Ca RETURN_SHIPPING: hàng trả về bị hỏng, mở từ apply-item-action (action = DEGRADED).
     * Cùng ràng buộc với {@link #open}: 2–5 ảnh + nhận xét, không có ca đang mở cho món.
     * Chạy trong transaction của nơi gọi.
     */
    DegradedItemCase openForReturn(Account moderator, ReturnRequest returnRequest, OrderItem orderItem,
                                   java.util.List<String> photos, String notes);

    DegradedItemCaseResponse decide(Account account, UUID id, DecideDegradedItemCaseRequest request);

    DegradedItemCaseDetailResponse getMine(Account account, UUID id);

    List<DegradedItemCaseDetailResponse> listMine(Account account, String status);

    List<DegradedItemCaseDetailResponse> listByWarehouse(Account moderator, String status);
}
