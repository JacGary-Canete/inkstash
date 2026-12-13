package com.inkstash.controller;

import com.inkstash.dto.BookingRequest;
import com.inkstash.dto.BookingResponse;
import com.inkstash.model.User;
import com.inkstash.service.BookingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
public class BookingController {

    private final BookingService service;

    public BookingController(BookingService service) {
        this.service = service;
    }

    // ----- CLIENT -----

    @PostMapping("/client/bookings")
    @PreAuthorize("hasRole('CLIENT')")
    public ResponseEntity<BookingResponse> create(
            @AuthenticationPrincipal User user, @Valid @RequestBody BookingRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(user, req));
    }

    @GetMapping("/client/bookings")
    @PreAuthorize("hasRole('CLIENT')")
    public ResponseEntity<List<BookingResponse>> listMine(@AuthenticationPrincipal User user) {
        return ResponseEntity.ok(service.listForClient(user));
    }

    @GetMapping("/client/bookings/{id}")
    @PreAuthorize("hasRole('CLIENT')")
    public ResponseEntity<BookingResponse> getMine(@AuthenticationPrincipal User user, @PathVariable Long id) {
        return ResponseEntity.ok(service.getForClient(user, id));
    }

    @PostMapping("/client/bookings/{id}/cancel")
    @PreAuthorize("hasRole('CLIENT')")
    public ResponseEntity<BookingResponse> cancelMine(@AuthenticationPrincipal User user, @PathVariable Long id) {
        return ResponseEntity.ok(service.cancelByClient(user, id));
    }

    // ----- ARTIST -----

    @GetMapping("/artist/bookings")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<List<BookingResponse>> listForArtist(@AuthenticationPrincipal User user) {
        return ResponseEntity.ok(service.listForArtist(user));
    }

    @PostMapping("/artist/bookings/{id}/complete")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<BookingResponse> complete(@AuthenticationPrincipal User user, @PathVariable Long id) {
        return ResponseEntity.ok(service.completeByArtist(user, id));
    }

    @PostMapping("/artist/bookings/{id}/cancel")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<BookingResponse> cancel(@AuthenticationPrincipal User user, @PathVariable Long id) {
        return ResponseEntity.ok(service.cancelByArtist(user, id));
    }
}