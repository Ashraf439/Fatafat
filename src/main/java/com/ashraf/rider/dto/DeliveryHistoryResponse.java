package com.ashraf.rider.dto;

import java.math.BigDecimal;
import java.util.List;

public record DeliveryHistoryResponse(List<DeliveryHistoryItem> items, int page, boolean hasNext, Today today) {
    public record Today(long delivered, BigDecimal cashCollected) {}
}