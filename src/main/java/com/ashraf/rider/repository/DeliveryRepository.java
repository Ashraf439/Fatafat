package com.ashraf.rider.repository;

import com.ashraf.rider.entity.Delivery;
import com.ashraf.rider.enums.DeliveryStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DeliveryRepository extends JpaRepository<Delivery, Long> {
    boolean existsByOrder_Id(Long id);

    Optional<Delivery> findByOrder_PublicId(UUID publicId);
    Optional<Delivery> findFirstByRider_IdAndDeliveryStatusNot(Long riderId, DeliveryStatus excluded);
    Optional<Delivery> findFirstByRider_IdAndDeliveryStatusIn(Long riderId, Collection<DeliveryStatus> statuses);

    @EntityGraph(attributePaths = {"order", "order.restaurant", "order.deliveryAddress"})
    Page<Delivery> findByRider_IdAndDeliveryStatusInOrderByDeliveryDatetimeDesc(
            Long riderId, Collection<DeliveryStatus> statuses, Pageable pageable);

    long countByRider_IdAndDeliveryStatusAndDeliveredAtGreaterThanEqual(
            Long riderId, DeliveryStatus status, LocalDateTime from);

    /** Cash collected on COD deliveries since `from`; null when there are none. */
    @Query("""
            select sum(o.totalAmount) from Delivery d join d.order o
            where d.rider.id = :riderId
              and d.deliveryStatus = com.ashraf.rider.enums.DeliveryStatus.DELIVERED
              and d.codCollected = true
              and d.deliveredAt >= :from
            """)
    BigDecimal sumCashCollectedSince(@Param("riderId") Long riderId, @Param("from") LocalDateTime from);
}
