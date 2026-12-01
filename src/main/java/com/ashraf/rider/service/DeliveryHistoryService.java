package com.ashraf.rider.service;

import com.ashraf.rider.dto.DeliveryHistoryItem;
import com.ashraf.rider.dto.DeliveryHistoryResponse;
import com.ashraf.rider.entity.Delivery;
import com.ashraf.rider.enums.DeliveryStatus;
import com.ashraf.rider.repository.DeliveryRepository;
import com.ashraf.shared.exception.BusinessRuleException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class DeliveryHistoryService {

    private static final int MAX_PAGE_SIZE = 50;

    private final DeliveryRepository deliveryRepository;

    public DeliveryHistoryService(DeliveryRepository deliveryRepository) {
        this.deliveryRepository = deliveryRepository;
    }

    @Transactional(readOnly = true)
    public DeliveryHistoryResponse history(Long riderId, String filter, int page, int size) {
        List<DeliveryStatus> statuses = switch (filter == null ? "ALL" : filter.toUpperCase()) {
            case "ALL" -> List.of(DeliveryStatus.DELIVERED, DeliveryStatus.CANCELLED);
            case "DELIVERED" -> List.of(DeliveryStatus.DELIVERED);
            case "CANCELLED" -> List.of(DeliveryStatus.CANCELLED);
            default -> throw new BusinessRuleException("Unknown filter: " + filter);
        };

        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<Delivery> result = deliveryRepository.findByRider_IdAndDeliveryStatusInOrderByDeliveryDatetimeDesc(
                riderId, statuses, PageRequest.of(Math.max(page, 0), safeSize));

        LocalDateTime midnight = LocalDate.now().atStartOfDay();
        long deliveredToday = deliveryRepository.countByRider_IdAndDeliveryStatusAndDeliveredAtGreaterThanEqual(
                riderId, DeliveryStatus.DELIVERED, midnight);
        BigDecimal cash = deliveryRepository.sumCashCollectedSince(riderId, midnight);

        return new DeliveryHistoryResponse(
                result.getContent().stream().map(DeliveryHistoryItem::from).toList(),
                result.getNumber(), result.hasNext(),
                new DeliveryHistoryResponse.Today(deliveredToday, cash == null ? BigDecimal.ZERO : cash));
    }
}