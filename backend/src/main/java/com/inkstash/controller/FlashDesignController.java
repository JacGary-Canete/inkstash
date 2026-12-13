package com.inkstash.controller;

import com.inkstash.dto.AvailabilityRequest;
import com.inkstash.dto.FlashDesignRequest;
import com.inkstash.dto.FlashDesignResponse;
import com.inkstash.model.FlashStyle;
import com.inkstash.model.User;
import com.inkstash.service.FlashDesignService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api")
public class FlashDesignController {

    private final FlashDesignService service;

    public FlashDesignController(FlashDesignService service) { this.service = service; }

    @GetMapping("/artist/designs")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<List<FlashDesignResponse>> listOwn(@AuthenticationPrincipal User user) {
        return ResponseEntity.ok(service.listOwn(user));
    }

    @PostMapping("/artist/designs")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<FlashDesignResponse> create(
            @AuthenticationPrincipal User user, @Valid @RequestBody FlashDesignRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(user, req));
    }

    @PutMapping("/artist/designs/{id}")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<FlashDesignResponse> update(
            @AuthenticationPrincipal User user, @PathVariable Long id,
            @Valid @RequestBody FlashDesignRequest req) {
        return ResponseEntity.ok(service.update(user, id, req));
    }

    @PutMapping("/artist/designs/{id}/availability")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<FlashDesignResponse> setAvailability(
            @AuthenticationPrincipal User user, @PathVariable Long id,
            @Valid @RequestBody AvailabilityRequest req) {
        return ResponseEntity.ok(service.setAvailability(user, id, req.available()));
    }

    @PostMapping("/artist/designs/{id}/image")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<FlashDesignResponse> uploadImage(
            @AuthenticationPrincipal User user, @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(service.uploadImage(user, id, file));
    }

    @DeleteMapping("/artist/designs/{id}")
    @PreAuthorize("hasRole('ARTIST')")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal User user, @PathVariable Long id) {
        service.delete(user, id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/client/designs")
    @PreAuthorize("hasRole('CLIENT')")
    public ResponseEntity<List<FlashDesignResponse>> browse(
            @AuthenticationPrincipal User user,
            @RequestParam(required = false) FlashStyle style) {
        return ResponseEntity.ok(service.browseAvailable(user, style));
    }
}