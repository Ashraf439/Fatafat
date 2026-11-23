package com.ashraf.restaurant.core.repository;

import com.ashraf.restaurant.core.entity.Order;
import com.ashraf.restaurant.core.enums.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, Long>, JpaSpecificationExecutor<Order> {

    @EntityGraph(attributePaths = {"restaurant"})
    Page<Order> findByCustomer_IdOrderByCreatedAtDesc(Long customerId, Pageable pageable);

    @EntityGraph(attributePaths = {"restaurant", "items", "deliveryAddress"})
    Optional<Order> findWithDetailsByIdAndCustomer_Id(Long id, Long customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.publicId = :publicId")
    Optional<Order> findByPublicIdForUpdate(@Param("publicId") UUID publicId);

    @EntityGraph(attributePaths = {"restaurant", "items", "deliveryAddress"})
    Optional<Order> findWithDetailsByPublicIdAndCustomer_Id(UUID publicId, Long customerId);

    @Query("select o.id from Order o where o.orderStatus = :status and o.createdAt < :cutoff")
    List<Long> findIdsByStatusCreatedBefore(@Param("status") OrderStatus status,
                                            @Param("cutoff") LocalDateTime cutoff);

    @EntityGraph(attributePaths = {"customer", "deliveryAddress", "items"})
    @Query("select o from Order o where o.restaurant.id = :restaurantId and o.orderStatus in :statuses " +
            "order by o.createdAt asc")
    List<Order> findQueueForRestaurant(@Param("restaurantId") Long restaurantId,
                                       @Param("statuses") Collection<OrderStatus> statuses);

    List<Order> findByRestaurant_IdAndOrderStatusInOrderByCreatedAtDesc(
            Long restaurantId, Collection<OrderStatus> statuses, Pageable pageable);

    @Query("select o.id from Order o where o.orderStatus = :status and o.updatedAt < :cutoff")
    List<Long> findIdsByStatusUpdatedBefore(@Param("status") OrderStatus status,
                                            @Param("cutoff") LocalDateTime cutoff);

    Optional<Order> findByOrderCode(String orderCode);

    /** Orders in this status with no rider that haven't changed since the cutoff (claim window elapsed). */
    @Query("select o.id from Order o where o.orderStatus = :status and o.delivery is null and o.updatedAt < :cutoff")
    List<Long> findIdsAwaitingRider(@Param("status") OrderStatus status, @Param("cutoff") LocalDateTime cutoff);

    /** Claimable orders for riders in a city: no rider yet, restaurant's default address in that city, oldest first. */
    @Query("""
            select o from Order o join o.restaurant r join r.addresses a
            where o.orderStatus in :statuses and o.delivery is null
              and a.isDefault = true and lower(trim(a.city)) = lower(trim(:city))
            order by o.createdAt asc
            """)
    List<Order> findOpenForCity(@Param("statuses") Collection<OrderStatus> statuses, @Param("city") String city);
}