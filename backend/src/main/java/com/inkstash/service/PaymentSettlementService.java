package com.inkstash.service;

import com.inkstash.model.Booking;
import com.inkstash.model.BookingStatus;
import com.inkstash.model.FlashDesign;
import com.inkstash.repository.BookingRepository;
import com.inkstash.repository.FlashDesignRepository;
import com.inkstash.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

/**
 * Turns a paid checkout into a confirmed booking. Kept separate from
 * PaymentService so it runs in its own transaction and can later be called
 * from a provider webhook as well as from the client's return page.
 */
@Service
public class PaymentSettlementService {

    private final BookingRepository bookings;
    private final FlashDesignRepository designs;
    private final UserRepository users;
    private final EntityManager em;
    private final ApplicationEventPublisher events;

    public PaymentSettlementService(BookingRepository bookings, FlashDesignRepository designs,
                                    UserRepository users, EntityManager em,
                                    ApplicationEventPublisher events) {
        this.bookings = bookings;
        this.designs = designs;
        this.users = users;
        this.em = em;
        this.events = events;
    }

    /**
     * Confirms a booking whose deposit the gateway reports as paid. Safe to call
     * more than once. Returns false when the payment arrived too late to keep the
     * slot (the hold expired and someone else took it, or the booking was cancelled).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean markPaid(Long bookingId) {
        Booking b = bookings.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));

        // Same lock BookingService.create takes: one booking change per artist at a time.
        users.findByIdForUpdate(b.getArtist().getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Artist not found"));
        em.refresh(b);

        if (b.getStatus() == BookingStatus.CONFIRMED || b.getStatus() == BookingStatus.COMPLETED) {
            return true; // already settled
        }
        if (b.getStatus() != BookingStatus.PENDING_PAYMENT && b.getStatus() != BookingStatus.EXPIRED) {
            return false; // cancelled
        }

        Instant now = Instant.now();
        boolean holdActive = b.getStatus() == BookingStatus.PENDING_PAYMENT && b.getLockExpiresAt().isAfter(now);
        if (!holdActive && !slotStillFree(b, now)) {
            return false;
        }

        FlashDesign design = b.getDesign();
        em.refresh(design);
        b.setStatus(BookingStatus.CONFIRMED);
        b.setPaidAt(now);
        design.setAvailable(false); // FR-003: a booked flash design leaves the catalog
        designs.save(design);
        bookings.save(b);
        // First (and only) transition to CONFIRMED: email goes out after commit.
        events.publishEvent(new BookingConfirmedEvent(b.getId()));
        return true;
    }

    /** A lapsed booking can still be honoured if nobody else took the design or the time. */
    private boolean slotStillFree(Booking b, Instant now) {
        Long designId = b.getDesign().getId();
        return designs.existsByIdAndAvailableTrue(designId)
                && bookings.countBlockingForDesign(designId, now) == 0
                && bookings.countBlockingForArtist(b.getArtist().getId(), b.getStartTime(), b.getEndTime(), now) == 0;
    }
}
