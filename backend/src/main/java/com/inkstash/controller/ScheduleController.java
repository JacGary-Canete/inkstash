package com.inkstash.controller;

import com.inkstash.dto.*;
import com.inkstash.model.User;
import com.inkstash.service.BookingService;
import com.inkstash.service.ScheduleService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api")
public class ScheduleController {

    private final ScheduleService service;
    private final BookingService bookingService;

    public ScheduleController(ScheduleService service, BookingService bookingService) {
        this.service = service;
        this.bookingService = bookingService;
    }

    @GetMapping("/artist/schedule")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<ScheduleResponse> getSchedule(@AuthenticationPrincipal User user) {
        return ResponseEntity.ok(service.getSchedule(user));
    }

    @PutMapping("/artist/schedule")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<ScheduleResponse> saveSchedule(
            @AuthenticationPrincipal User user, @Valid @RequestBody ScheduleRequest req) {
        return ResponseEntity.ok(service.saveSchedule(user, req));
    }

    @PostMapping("/artist/days-off")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<DayOffDto> addDayOff(
            @AuthenticationPrincipal User user, @Valid @RequestBody DayOffRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addDayOff(user, req));
    }

    @DeleteMapping("/artist/days-off/{id}")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<Void> removeDayOff(@AuthenticationPrincipal User user, @PathVariable Long id) {
        service.removeDayOff(user, id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/artists/{artistId}/slots")
    @PreAuthorize("hasRole('CLIENT')")
    public ResponseEntity<List<SlotDto>> slots(
            @PathVariable Long artistId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(bookingService.availableSlots(artistId, date));
    }
}