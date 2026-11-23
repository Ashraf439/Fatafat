package com.ashraf.rider.service;

import com.ashraf.commerce.enums.PaymentMethod;
import com.ashraf.commerce.enums.PaymentStatus;
import com.ashraf.core.entity.User;
import com.ashraf.customer.entity.Customer;
import com.ashraf.customer.entity.CustomerAddress;
import com.ashraf.customer.service.CustomerLookupService;
import com.ashraf.restaurant.core.entity.Order;
import com.ashraf.restaurant.core.entity.RestaurantAddress;
import com.ashraf.restaurant.core.enums.OrderStatus;
import com.ashraf.restaurant.core.service.RestaurantAccessService;
import com.ashraf.rider.dto.ActiveDeliveryResponse;
import com.ashraf.rider.dto.DeliveryTrackingResponse;
import com.ashraf.rider.entity.Delivery;
import com.ashraf.rider.entity.Rider;
import com.ashraf.rider.enums.DeliveryStatus;
import com.ashraf.rider.repository.DeliveryRepository;
import com.ashraf.shared.exception.BusinessRuleException;
import com.ashraf.shared.exception.ResourceNotFoundException;
import com.ashraf.shared.utils.GeoUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
public class DeliveryService {

    private static final Map<DeliveryStatus, DeliveryStatus> NEXT = Map.of(
            DeliveryStatus.PENDING, DeliveryStatus.PICKED_UP,
            DeliveryStatus.PICKED_UP, DeliveryStatus.ON_THE_WAY,
            DeliveryStatus.ON_THE_WAY, DeliveryStatus.DELIVERED);

    private static final List<DeliveryStatus> IN_PROGRESS =
            List.of(DeliveryStatus.PENDING, DeliveryStatus.PICKED_UP, DeliveryStatus.ON_THE_WAY);

    private final DeliveryRepository deliveryRepository;
    private final CustomerLookupService customerLookup;
    private final RestaurantAccessService restaurantAccess;
    private final RoutingService routingService;

    @Value("${delivery.max-handoff-distance-meters:150}")
    private double maxHandoffDistanceMeters;

    public DeliveryService(DeliveryRepository deliveryRepository, CustomerLookupService customerLookup,
                           RestaurantAccessService restaurantAccess, RoutingService routingService) {
        this.deliveryRepository = deliveryRepository;
        this.customerLookup = customerLookup;
        this.restaurantAccess = restaurantAccess;
        this.routingService = routingService;
    }

    // ---- rider-side transitions --------------------------------------------------------

    @Transactional
    public ActiveDeliveryResponse advance(Long riderId, UUID orderPublicId, DeliveryStatus target,
                            BigDecimal currentLat, BigDecimal currentLng, String otp, Boolean codCollected) {
        Delivery delivery = ownedByRider(riderId, orderPublicId);
        DeliveryStatus current = delivery.getDeliveryStatus();
        if (NEXT.get(current) != target) {
            throw new BusinessRuleException("Delivery is " + current + ", can't move to " + target);
        }

        // Riders can claim while the food is still cooking; the handoff waits for the restaurant to dispatch.
        if (target == DeliveryStatus.PICKED_UP && delivery.getOrder().getOrderStatus() != OrderStatus.OUT_FOR_DELIVERY) {
            throw new BusinessRuleException("The restaurant hasn't handed this order over yet.");
        }

        if (target == DeliveryStatus.DELIVERED) {
            verifyHandoff(delivery, currentLat, currentLng, otp, codCollected);
        }

        delivery.setDeliveryStatus(target);
        if (target == DeliveryStatus.PICKED_UP) delivery.setPickedUpAt(LocalDateTime.now());
        if (target == DeliveryStatus.DELIVERED) {
            delivery.setDeliveredAt(LocalDateTime.now());
            delivery.getOrder().setOrderStatus(OrderStatus.DELIVERED);
            if (delivery.getOrder().getPaymentMethod() == PaymentMethod.CASH) {
                delivery.getOrder().setPaymentStatus(PaymentStatus.PAID); // cash collected at the door
            }
            delivery.getRider().setIsAvailable(true);
        }
        return ActiveDeliveryResponse.from(delivery);
    }

    private void verifyHandoff(Delivery delivery, BigDecimal currentLat, BigDecimal currentLng,
                               String otp, Boolean codCollected) {
        if (currentLat == null || currentLng == null) {
            throw new BusinessRuleException("Current location is required to complete delivery.");
        }
        CustomerAddress drop = delivery.getOrder().getDeliveryAddress();
        if (drop != null && drop.getLatitude() != null && drop.getLongitude() != null) {
            double distance = GeoUtils.distanceMeters(
                    currentLat.doubleValue(), currentLng.doubleValue(),
                    drop.getLatitude().doubleValue(), drop.getLongitude().doubleValue());
            if (distance > maxHandoffDistanceMeters) {
                throw new BusinessRuleException(
                        "You're " + Math.round(distance) + "m from the delivery address — move closer to complete delivery.");
            }
        } else {
            // Older / manually typed addresses may have no map pin. There's nothing to measure against,
            // so the proximity check can't run; OTP and cash checks below still apply.
            log.warn("Order {}: delivery address has no map location, skipping the handoff distance check",
                    delivery.getOrder().getId());
        }

        if (Boolean.TRUE.equals(delivery.getOtpRequired())
                && (otp == null || !otp.equals(delivery.getDeliveryOtp()))) {
            throw new BusinessRuleException("Incorrect or missing delivery OTP.");
        }

        if (delivery.getOrder().getPaymentMethod() == PaymentMethod.CASH) {
            if (!Boolean.TRUE.equals(codCollected)) {
                throw new BusinessRuleException("Please confirm cash collection before completing delivery.");
            }
            delivery.setCodCollected(true);
        }
    }

    /**
     * The order was cancelled after a rider claimed it: close the delivery and put the rider back on
     * the market. Their app's next location ping re-adds them to the matching map.
     */
    @Transactional
    public void cancelForOrder(Order order) {
        deliveryRepository.findByOrder_PublicId(order.getPublicId())
                .filter(d -> IN_PROGRESS.contains(d.getDeliveryStatus()))
                .ifPresent(d -> {
                    d.setDeliveryStatus(DeliveryStatus.CANCELLED);
                    d.getRider().setIsAvailable(true);
                });
    }

    @Transactional(readOnly = true)
    public Optional<ActiveDeliveryResponse> getActiveDelivery(Long riderId) {
        // Cancelled deliveries are finished too, so only look at the in-progress states.
        return deliveryRepository.findFirstByRider_IdAndDeliveryStatusIn(riderId, IN_PROGRESS)
                .map(ActiveDeliveryResponse::from);
    }

    // ---- tracking, for the customer & restaurant apps ----------------------------------

    @Transactional(readOnly = true)
    public DeliveryTrackingResponse trackForCustomer(User user, UUID orderPublicId) {
        Customer customer = customerLookup.requireCustomer(user);
        Delivery delivery = deliveryRepository.findByOrder_PublicId(orderPublicId)
                .filter(d -> d.getOrder().getCustomer().getId().equals(customer.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Delivery not found"));
        return toTrackingResponse(delivery, true);
    }

    @Transactional(readOnly = true)
    public DeliveryTrackingResponse trackForRestaurant(User user, UUID orderPublicId) {
        Long restaurantId = restaurantAccess.resolveRestaurantId(user);
        Delivery delivery = deliveryRepository.findByOrder_PublicId(orderPublicId)
                .filter(d -> d.getOrder().getRestaurant().getId().equals(restaurantId))
                .orElseThrow(() -> new ResourceNotFoundException("Delivery not found"));
        return toTrackingResponse(delivery, false);
    }

    // DeliveryService — trackForCustomer passes true, trackForRestaurant passes false
    private DeliveryTrackingResponse toTrackingResponse(Delivery delivery, boolean includeOtp) {
        Order order = delivery.getOrder();
        RestaurantAddress pickup = defaultAddress(order);
        CustomerAddress drop = order.getDeliveryAddress();
        Rider rider = delivery.getRider();

        return new DeliveryTrackingResponse(
                delivery.getDeliveryStatus().name(), rider.getName(), rider.getUser().getPhoneNumber(),
                rider.getVehicleType(), rider.getVehicleNumber(),
                pickup != null ? pickup.getLatitude() : null, pickup != null ? pickup.getLongitude() : null,
                drop.getLatitude(), drop.getLongitude(), "/topic/delivery/" + order.getPublicId() + "/location",
                delivery.getOtpRequired(),
                includeOtp && Boolean.TRUE.equals(delivery.getOtpRequired()) ? delivery.getDeliveryOtp() : null);
    }

    // ---- routing, for the rider's map ---------------------------------------------------

    @Transactional(readOnly = true)
    public RoutingService.RouteResult routeFor(Long riderId, UUID orderPublicId, BigDecimal currentLat, BigDecimal currentLng) {
        Delivery delivery = ownedByRider(riderId, orderPublicId);
        Order order = delivery.getOrder();

        BigDecimal destLat, destLng;
        if (delivery.getDeliveryStatus() == DeliveryStatus.PENDING) {
            RestaurantAddress pickup = defaultAddress(order);
            if (pickup == null) throw new IllegalStateException("Restaurant has no address on file");
            destLat = pickup.getLatitude(); destLng = pickup.getLongitude();
        } else {
            CustomerAddress drop = order.getDeliveryAddress();
            destLat = drop.getLatitude(); destLng = drop.getLongitude();
        }
        if (destLat == null || destLng == null) {
            throw new BusinessRuleException("This address has no map location, so no route can be drawn. Use the written address.");
        }
        return routingService.route(currentLat, currentLng, destLat, destLng);
    }

    private Delivery ownedByRider(Long riderId, UUID orderPublicId) {
        return deliveryRepository.findByOrder_PublicId(orderPublicId)
                .filter(d -> d.getRider().getId().equals(riderId))
                .orElseThrow(() -> new ResourceNotFoundException("Delivery not found"));
    }

    private RestaurantAddress defaultAddress(Order order) {
        return order.getRestaurant().getAddresses().stream()
                .filter(a -> Boolean.TRUE.equals(a.getIsDefault()))
                .findFirst().orElse(null);
    }

}