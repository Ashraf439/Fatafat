package com.ashraf.rider.dto;

import com.ashraf.customer.entity.CustomerAddress;
import com.ashraf.restaurant.core.entity.Order;
import com.ashraf.rider.entity.Delivery;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public record DeliveryHistoryItem(UUID orderPublicId, String orderCode, String status,
                                  String restaurantName, String dropArea,
                                  String paymentMethod, BigDecimal totalAmount, boolean codCollected,
                                  int itemCount,
                                  LocalDateTime assignedAt, LocalDateTime pickedUpAt, LocalDateTime deliveredAt) {

    public static DeliveryHistoryItem from(Delivery d) {
        Order o = d.getOrder();
        CustomerAddress drop = o.getDeliveryAddress();
        int itemCount = o.getItems() == null ? 0
                : o.getItems().stream().mapToInt(i -> i.getQuantity() == null ? 0 : i.getQuantity()).sum();

        return new DeliveryHistoryItem(
                o.getPublicId(), o.getOrderCode(), d.getDeliveryStatus().name(),
                o.getRestaurant().getName(),
                drop == null ? null : Stream.of(drop.getLandmark(), drop.getCity())
                        .filter(Objects::nonNull).map(String::trim).filter(s -> !s.isEmpty())
                        .collect(Collectors.joining(", ")),
                o.getPaymentMethod() != null ? o.getPaymentMethod().name() : null,
                o.getTotalAmount(), Boolean.TRUE.equals(d.getCodCollected()),
                itemCount,
                d.getDeliveryDatetime(), d.getPickedUpAt(), d.getDeliveredAt());
    }
}