package com.rehome.rehome.service;

import com.rehome.rehome.dto.response.QueueClaimResponse;
import com.rehome.rehome.dto.response.QueueItemResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.QueueType;
import com.rehome.rehome.entity.marketplace.QueueItem;
import com.rehome.rehome.entity.marketplace.Warehouse;
import java.util.List;
import java.util.Optional;

public interface QueueService {

    List<QueueItemResponse> list(String type, Account moderator);

    List<QueueItemResponse> list(String type, Boolean mine, Account moderator);

    QueueClaimResponse claim(String id, Account moderator);

    void release(String id, Account moderator);

    void requireNotClaimedByOther(QueueType type, String refId, Account moderator);

    boolean claimForModeratorIfFree(QueueType type, String refId, Account moderator);

    QueueItem enqueue(QueueType type, String refId, Warehouse warehouse);

    void dequeue(QueueType type, String refId);

    /** Id của QueueItem đang mở theo (type, refId), rỗng nếu không còn trong hàng đợi. */
    Optional<String> findItemId(QueueType type, String refId);
}
