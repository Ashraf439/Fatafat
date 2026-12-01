package com.ashraf.rider.service;

import com.ashraf.restaurant.core.entity.Order;
import com.ashraf.restaurant.core.entity.RestaurantAddress;
import com.ashraf.restaurant.core.enums.OrderStatus;
import com.ashraf.restaurant.core.repository.OrderRepository;
import com.ashraf.restaurant.core.repository.RestaurantRepository;
import com.ashraf.restaurant.onboarding.enums.RestaurantOnboardingStatus;
import com.ashraf.rider.dto.ActiveDeliveryResponse;
import com.ashraf.rider.dto.OpenOrderResponse;
import com.ashraf.rider.entity.Rider;
import com.ashraf.rider.enums.DeliveryStatus;
import com.ashraf.rider.enums.RiderVerificationStatus;
import com.ashraf.rider.repository.DeliveryRepository;
import com.ashraf.rider.repository.RiderRepository;
import com.ashraf.shared.exception.BusinessRuleException;
import com.ashraf.shared.exception.ConflictException;
import com.ashraf.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The pull model: every online rider sees the open orders in their city, oldest first, and the
 * first to claim one gets it. The fallback auto-assignment (RiderAssignmentRetryJob) only touches
 * orders that stay unclaimed after dispatch.
 */
@Service
public class OpenOrderService {

    /** Claimable from the moment the restaurant accepts, so the rider can ride over while it cooks. */
    public static final List<OrderStatus> CLAIMABLE =
            List.of(OrderStatus.ACCEPTED, OrderStatus.PREPARING, OrderStatus.OUT_FOR_DELIVERY);

    private static final List<DeliveryStatus> IN_PROGRESS =
            List.of(DeliveryStatus.PENDING, DeliveryStatus.PICKED_UP, DeliveryStatus.ON_THE_WAY);

    private final OrderRepository orderRepository;
    private final RestaurantRepository restaurantRepository;
    private final RiderRepository riderRepository;
    private final DeliveryRepository deliveryRepository;
    private final RiderMatchingService riderMatchingService;

    public OpenOrderService(OrderRepository orderRepository, RestaurantRepository restaurantRepository,
                            RiderRepository riderRepository, DeliveryRepository deliveryRepository,
                            RiderMatchingService riderMatchingService) {
        this.orderRepository = orderRepository;
        this.restaurantRepository = restaurantRepository;
        this.riderRepository = riderRepository;
        this.deliveryRepository = deliveryRepository;
        this.riderMatchingService = riderMatchingService;
    }

    public record OpenOrdersResult(String city, List<OpenOrderResponse> orders) {}

    @Transactional(readOnly = true)
    public OpenOrdersResult listOpen(Long riderId) {
        Rider rider = requireRider(riderId);
        String city = blankToNull(rider.getOperatingCity());
        if (city == null) return new OpenOrdersResult(null, List.of());

        List<OpenOrderResponse> orders = orderRepository.findOpenForCity(CLAIMABLE, city).stream()
                .map(o -> OpenOrderResponse.from(o, defaultAddress(o)))
                .toList();
        return new OpenOrdersResult(city, orders);
    }

    /**
     * First come, first served. The order row is locked for the duration, so concurrent claims for the
     * same order run one after another and every claim after the first sees the delivery and gets a 409.
     */
    @Transactional
    public ActiveDeliveryResponse claim(Long riderId, UUID orderPublicId) {
        Rider rider = requireRider(riderId);
        if (rider.getVerificationStatus() != RiderVerificationStatus.APPROVED) {
            throw new BusinessRuleException("Your account is still pending verification.");
        }
        if (deliveryRepository.findFirstByRider_IdAndDeliveryStatusIn(riderId, IN_PROGRESS).isPresent()) {
            throw new BusinessRuleException("Finish your current delivery before taking another order.");
        }
        if (!Boolean.TRUE.equals(rider.getIsAvailable())) {
            throw new BusinessRuleException("Go online to take orders.");
        }

        Order order = orderRepository.findByPublicIdForUpdate(orderPublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (deliveryRepository.existsByOrder_Id(order.getId()) || !CLAIMABLE.contains(order.getOrderStatus())) {
            throw new ConflictException("Another rider already took this order.");
        }

        RestaurantAddress pickup = defaultAddress(order);
        String riderCity = blankToNull(rider.getOperatingCity());
        if (pickup == null || riderCity == null || pickup.getCity() == null
                || !normalize(pickup.getCity()).equals(normalize(riderCity))) {
            throw new BusinessRuleException("This order isn't in your city.");
        }

        riderMatchingService.createDelivery(order, rider, pickup);
        return deliveryRepository.findByOrder_PublicId(orderPublicId)
                .map(ActiveDeliveryResponse::from)
                .orElseThrow(() -> new IllegalStateException("Delivery missing right after claim"));
    }

    @Transactional(readOnly = true)
    public List<String> cities() {
        return restaurantRepository.findCitiesWithStatus(RestaurantOnboardingStatus.LIVE);
    }

    @Transactional
    public String setCity(Long riderId, String city) {
        String trimmed = blankToNull(city);
        if (trimmed == null) throw new BusinessRuleException("Pick a city.");
        String match = cities().stream()
                .filter(c -> normalize(c).equals(normalize(trimmed)))
                .findFirst()
                .orElseThrow(() -> new BusinessRuleException("We don't deliver in " + trimmed + " yet."));
        requireRider(riderId).setOperatingCity(match);
        return match;
    }

    private Rider requireRider(Long riderId) {
        return riderRepository.findById(riderId).orElseThrow(() -> new ResourceNotFoundException("Rider not found"));
    }

    private static RestaurantAddress defaultAddress(Order order) {
        return order.getRestaurant().getAddresses().stream()
                .filter(a -> Boolean.TRUE.equals(a.getIsDefault()))
                .findFirst().orElse(null);
    }

    private static String normalize(String s) {
        return s.trim().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
