package com.ashraf.rider.controller;

import com.ashraf.customer.security.CustomUserDetails;
import com.ashraf.rider.dto.ActiveDeliveryResponse;
import com.ashraf.rider.dto.DeliveryHistoryResponse;
import com.ashraf.rider.dto.UpdateDeliveryStatusRequest;
import com.ashraf.rider.service.DeliveryHistoryService;
import com.ashraf.rider.service.DeliveryService;
import com.ashraf.rider.service.RoutingService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.UUID;

@RestController
@RequestMapping("/api/rider/deliveries")
public class RiderOrderController {

    private final DeliveryService deliveryService;
    private final DeliveryHistoryService historyService;

    public RiderOrderController(DeliveryService deliveryService, DeliveryHistoryService historyService) {
        this.deliveryService = deliveryService;
        this.historyService = historyService;
    }

    @GetMapping("/active")
    public ResponseEntity<ActiveDeliveryResponse> active(@AuthenticationPrincipal CustomUserDetails principal) {
        Long riderId = principal.getUser().getRider().getId();
        return deliveryService.getActiveDelivery(riderId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/{orderId}/route")
    public ResponseEntity<RoutingService.RouteResult> route(@AuthenticationPrincipal CustomUserDetails principal,
                                                            @PathVariable UUID orderId,
                                                            @RequestParam BigDecimal currentLat,
                                                            @RequestParam BigDecimal currentLng) {
        Long riderId = principal.getUser().getRider().getId();
        return ResponseEntity.ok(deliveryService.routeFor(riderId, orderId, currentLat, currentLng));
    }

    @PatchMapping("/{orderId}/status")
    public ResponseEntity<ActiveDeliveryResponse> updateStatus(@AuthenticationPrincipal CustomUserDetails principal,
                                                               @PathVariable UUID orderId,
                                                               @Valid @RequestBody UpdateDeliveryStatusRequest request) {
        Long riderId = principal.getUser().getRider().getId();
        return ResponseEntity.ok(deliveryService.advance(riderId, orderId, request.status(),
                request.currentLat(), request.currentLng(), request.otp(), request.codCollected()));
    }

    @GetMapping("/history")
    public ResponseEntity<DeliveryHistoryResponse> history(@AuthenticationPrincipal CustomUserDetails principal,
                                                           @RequestParam(defaultValue = "ALL") String status,
                                                           @RequestParam(defaultValue = "0") int page,
                                                           @RequestParam(defaultValue = "20") int size) {
        Long riderId = principal.getUser().getRider().getId();
        return ResponseEntity.ok(historyService.history(riderId, status, page, size));
    }

}
