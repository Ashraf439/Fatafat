package com.ashraf.rider.dto;

import com.ashraf.customer.entity.CustomerAddress;
import com.ashraf.restaurant.core.entity.Order;
import com.ashraf.restaurant.core.entity.RestaurantAddress;
import com.ashraf.shared.utils.GeoUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * An order any rider in the city may claim. Deliberately thin on the customer side: only the drop
 * locality and the trip length. Name, phone, exact address and coordinates are revealed to the
 * rider who wins the claim (via ActiveDeliveryResponse).
 */
public record OpenOrderResponse(UUID orderPublicId, String orderCode, String orderStatus,
                                String restaurantName, String pickupAddress,
                                BigDecimal pickupLatitude, BigDecimal pickupLongitude,
                                String dropArea, Double tripDistanceMeters,
                                int itemCount, BigDecimal totalAmount, String paymentMethod,
                                LocalDateTime placedAt) {

    public static OpenOrderResponse from(Order order, RestaurantAddress pickup) {
        CustomerAddress drop = order.getDeliveryAddress();

        Double trip = null;
        if (pickup != null && pickup.getLatitude() != null && pickup.getLongitude() != null
                && drop != null && drop.getLatitude() != null && drop.getLongitude() != null) {
            trip = GeoUtils.distanceMeters(pickup.getLatitude().doubleValue(), pickup.getLongitude().doubleValue(),
                    drop.getLatitude().doubleValue(), drop.getLongitude().doubleValue());
        }

        int itemCount = order.getItems() == null ? 0
                : order.getItems().stream().mapToInt(i -> i.getQuantity() == null ? 0 : i.getQuantity()).sum();

        return new OpenOrderResponse(
                order.getPublicId(), order.getOrderCode(), order.getOrderStatus().name(),
                order.getRestaurant().getName(),
                pickup != null ? join(pickup.getStreet(), pickup.getLandmark(), pickup.getCity()) : null,
                pickup != null ? pickup.getLatitude() : null, pickup != null ? pickup.getLongitude() : null,
                drop != null ? join(drop.getLandmark(), drop.getCity()) : null,
                trip, itemCount, order.getTotalAmount(),
                order.getPaymentMethod() != null ? order.getPaymentMethod().name() : null,
                order.getOrderDate() != null ? order.getOrderDate() : order.getCreatedAt());
    }

    private static String join(String... parts) {
        return Stream.of(parts).filter(Objects::nonNull).map(String::trim).filter(s -> !s.isEmpty())
                .collect(Collectors.joining(", "));
    }
}
