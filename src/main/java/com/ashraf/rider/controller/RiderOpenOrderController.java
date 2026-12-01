package com.ashraf.rider.controller;

import com.ashraf.customer.security.CustomUserDetails;
import com.ashraf.rider.dto.ActiveDeliveryResponse;
import com.ashraf.rider.service.OpenOrderService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/rider")
public class RiderOpenOrderController {

    private final OpenOrderService openOrderService;

    public RiderOpenOrderController(OpenOrderService openOrderService) {
        this.openOrderService = openOrderService;
    }

    /** Claimable orders in the rider's city, oldest first. city is null when the rider hasn't set one. */
    @GetMapping("/orders/open")
    public ResponseEntity<OpenOrderService.OpenOrdersResult> open(@AuthenticationPrincipal CustomUserDetails principal) {
        return ResponseEntity.ok(openOrderService.listOpen(riderId(principal)));
    }

    /** 200 with the delivery when this rider got it; 409 when another rider was first. */
    @PostMapping("/orders/{orderId}/claim")
    public ResponseEntity<ActiveDeliveryResponse> claim(@AuthenticationPrincipal CustomUserDetails principal,
                                                        @PathVariable UUID orderId) {
        return ResponseEntity.ok(openOrderService.claim(riderId(principal), orderId));
    }

    @GetMapping("/cities")
    public ResponseEntity<List<String>> cities() {
        return ResponseEntity.ok(openOrderService.cities());
    }

    public record SetCityRequest(String city) {}

    @PutMapping("/profile/city")
    public ResponseEntity<Map<String, String>> setCity(@AuthenticationPrincipal CustomUserDetails principal,
                                                       @RequestBody SetCityRequest request) {
        return ResponseEntity.ok(Map.of("operatingCity", openOrderService.setCity(riderId(principal), request.city())));
    }

    private static Long riderId(CustomUserDetails principal) {
        return principal.getUser().getRider().getId();
    }
}
