package com.inkstash.controller;

import com.inkstash.dto.BookingResponse;
import com.inkstash.model.User;
import com.inkstash.service.PaymentService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/client/bookings")
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    @PostMapping("/{id}/checkout")
    @PreAuthorize("hasRole('CLIENT')")
    public ResponseEntity<Map<String, String>> checkout(@AuthenticationPrincipal User user, @PathVariable Long id) {
        return ResponseEntity.ok(Map.of("checkoutUrl", service.startCheckout(user, id)));
    }

    @PostMapping("/{id}/confirm-payment")
    @PreAuthorize("hasRole('CLIENT')")
    public ResponseEntity<BookingResponse> confirm(@AuthenticationPrincipal User user, @PathVariable Long id) {
        return ResponseEntity.ok(service.confirmPayment(user, id));
    }
}
