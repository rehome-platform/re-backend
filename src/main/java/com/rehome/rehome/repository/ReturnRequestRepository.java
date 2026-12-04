package com.rehome.rehome.repository;

import com.rehome.rehome.entity.enums.ReturnRequestStatus;
import com.rehome.rehome.entity.marketplace.ReturnRequest;
import com.rehome.rehome.entity.marketplace.Warehouse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReturnRequestRepository extends JpaRepository<ReturnRequest, UUID> {
    interface ProductReturnReference {
        String getProductId();
        UUID getReturnRequestId();
        ReturnRequestStatus getStatus();
        com.rehome.rehome.entity.enums.ReturnedItemAction getItemAction();
        Boolean getDegraded();
    }

    @Query("select i.product.id as productId, r.id as returnRequestId, r.status as status, "
            + "r.itemAction as itemAction, r.degraded as degraded "
            + "from ReturnRequest r join OrderItem i on i.order = r.order "
            + "where i.product.id in :productIds and not exists ("
            + "select newer.id from ReturnRequest newer join OrderItem ni on ni.order = newer.order "
            + "where ni.product.id = i.product.id and newer.createdAt > r.createdAt) "
            + "order by r.createdAt desc, r.id desc")
    List<ProductReturnReference> findLatestReturnsByProductIds(@Param("productIds") Collection<String> productIds);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ReturnRequest r where r.id = :id")
    Optional<ReturnRequest> findByIdForUpdate(@Param("id") UUID id);

    Optional<ReturnRequest> findByGhnReturnTrackingCode(String ghnReturnTrackingCode);

    boolean existsByOrder_IdAndStatusIn(UUID orderId, List<ReturnRequestStatus> statuses);

    Optional<ReturnRequest> findFirstByOrder_IdOrderByCreatedAtDesc(UUID orderId);

    @Query("select r.order.id, r.id from ReturnRequest r where r.order.id in :orderIds order by r.createdAt desc")
    List<Object[]> findOrderIdAndIdByOrderIds(@Param("orderIds") Collection<UUID> orderIds);

    Page<ReturnRequest> findByOrder_Buyer_IdOrderByCreatedAtDesc(UUID buyerId, Pageable pageable);

    List<ReturnRequest> findAllByOrder_IdAndIdNotOrderByCreatedAtDesc(UUID orderId, UUID excludeId);

    Page<ReturnRequest> findByOrder_Warehouse_IdAndStatusInOrderByCreatedAtAsc(
            UUID warehouseId, List<ReturnRequestStatus> statuses, Pageable pageable);

    @Query("select o.buyer.id, count(r) from ReturnRequest r join r.order o "
            + "where o.buyer.id in :buyerIds and r.status in :statuses group by o.buyer.id")
    List<Object[]> countByOrderBuyerIdsInAndStatusIn(@Param("buyerIds") Collection<UUID> buyerIds,
                                                     @Param("statuses") Collection<ReturnRequestStatus> statuses);

    @Query("select r.id from ReturnRequest r "
            + "where r.status = com.rehome.rehome.entity.enums.ReturnRequestStatus.PENDING "
            + "and r.order.warehouse = :warehouse")
    List<UUID> findPendingIdsByWarehouse(@Param("warehouse") Warehouse warehouse);

    @Query("select r.id from ReturnRequest r "
            + "where r.status = com.rehome.rehome.entity.enums.ReturnRequestStatus.INVALID "
            + "and r.shipBackStatus = com.rehome.rehome.entity.enums.ShipBackStatus.PAID "
            + "and r.order.warehouse = :warehouse")
    List<UUID> findPaidShipBackIdsByWarehouse(@Param("warehouse") Warehouse warehouse);

    List<ReturnRequest> findAllByStatusAndHandoverDeadlineBefore(ReturnRequestStatus status, Instant deadline);

    // Chỉ lấy id: job khoá từng dòng bằng findByIdForUpdate rồi kiểm tra lại trên dữ liệu mới nhất
    @Query("select r.id from ReturnRequest r "
            + "where r.status = com.rehome.rehome.entity.enums.ReturnRequestStatus.INVALID "
            + "and r.pickupDeadline < :now and r.resolvedAt is null and r.pickedUpAt is null "
            + "order by r.pickupDeadline asc")
    List<UUID> findUncollectedInvalidIdsPastPickupDeadline(@Param("now") Instant now);

    @Query("select r from ReturnRequest r join fetch r.order where r.id in :ids")
    List<ReturnRequest> findAllWithOrderByIdIn(@Param("ids") Collection<UUID> ids);

    List<ReturnRequest> findAllByStatusAndPickupDeadlineBetweenAndResolvedAtIsNullAndPickedUpAtIsNull(
            ReturnRequestStatus status, Instant from, Instant to);

    List<ReturnRequest> findAllByShipBackStatusAndShipBackFeeDeadlineBefore(
            com.rehome.rehome.entity.enums.ShipBackStatus shipBackStatus, Instant deadline);

    Optional<ReturnRequest> findByShipBackTrackingCode(String shipBackTrackingCode);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ReturnRequest r where r.shipBackVnpTxnRef = :vnpTxnRef")
    Optional<ReturnRequest> findByShipBackVnpTxnRefForUpdate(@Param("vnpTxnRef") String vnpTxnRef);

    @Query("select r from ReturnRequest r join fetch r.order o "
            + "where o.buyer.id = :memberId "
            + "and r.status = com.rehome.rehome.entity.enums.ReturnRequestStatus.INVALID "
            + "and r.createdAt >= :since order by r.createdAt desc")
    List<ReturnRequest> findRecentInvalidByBuyerId(@Param("memberId") UUID memberId, @Param("since") Instant since);

    @Query("select r from ReturnRequest r join fetch r.order o "
            + "where o.buyer.id = :memberId and o.warehouse.id = :warehouseId "
            + "and r.status = com.rehome.rehome.entity.enums.ReturnRequestStatus.INVALID "
            + "and r.createdAt >= :since order by r.createdAt desc")
    List<ReturnRequest> findRecentInvalidByBuyerIdAndWarehouseId(
            @Param("memberId") UUID memberId, @Param("warehouseId") UUID warehouseId,
            @Param("since") Instant since);

    // Hàng trả hợp lệ được chọn "trả lại người bán", người ký gửi chưa đến quầy nhận
    @Query("select distinct r from ReturnRequest r join fetch r.order o, OrderItem oi "
            + "where oi.order = o and oi.product.member.id = :sellerId and o.warehouse.id = :warehouseId "
            + "and r.status = com.rehome.rehome.entity.enums.ReturnRequestStatus.VALID "
            + "and r.itemAction = com.rehome.rehome.entity.enums.ReturnedItemAction.RETURN_TO_SELLER "
            + "and r.sellerPickedUpAt is null order by r.resolvedAt asc")
    List<ReturnRequest> findPendingReturnToSellerBySellerIdAndWarehouseId(
            @Param("sellerId") UUID sellerId, @Param("warehouseId") UUID warehouseId);
}
