package com.ashraf.rider.service;

import com.ashraf.restaurant.core.enums.OrderStatus;
import com.ashraf.restaurant.core.repository.OrderRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
public class RiderAssignmentRetryJob {

    private final OrderRepository orderRepository;
    private final RiderMatchingService riderMatchingService;

    @Value("${delivery.claim-window-minutes:3}")
    private long claimWindowMinutes;

    public RiderAssignmentRetryJob(OrderRepository orderRepository, RiderMatchingService riderMatchingService) {
        this.orderRepository = orderRepository;
        this.riderMatchingService = riderMatchingService;
    }

    @Scheduled(fixedDelay = 15_000)
    @Transactional
    public void retryUnassignedDeliveries() {
        // Riders get the first chance to claim; only orders dispatched and still unclaimed after the
        // claim window are auto-assigned to the nearest online rider.
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(claimWindowMinutes);
        List<Long> ids = orderRepository.findIdsAwaitingRider(OrderStatus.OUT_FOR_DELIVERY, cutoff);
        for (Long id : ids) {
            orderRepository.findByIdForUpdate(id).ifPresent(order -> {
                boolean assigned = riderMatchingService.attemptAssign(order);
                if (!assigned) {
                    log.info("No rider available yet for order {}", order.getId());
                }
            });
        }
    }
}