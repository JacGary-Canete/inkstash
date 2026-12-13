package com.inkstash.service;

import com.inkstash.repository.BookingRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends confirmation emails once the booking is safely committed. AFTER_COMMIT
 * means a rolled-back confirmation never sends mail; @Async means the client's
 * confirm-payment request does not wait for the SMTP server.
 */
@Component
public class BookingEmailListener {

    private static final Logger log = LoggerFactory.getLogger(BookingEmailListener.class);

    private final BookingRepository bookings;
    private final EmailService email;

    public BookingEmailListener(BookingRepository bookings, EmailService email) {
        this.bookings = bookings;
        this.email = email;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBookingConfirmed(BookingConfirmedEvent event) {
        try {
            bookings.findById(event.bookingId()).ifPresentOrElse(
                    email::sendBookingConfirmation,
                    () -> log.warn("Confirmed booking {} not found; no email sent", event.bookingId()));
        } catch (RuntimeException e) {
            log.warn("Could not prepare confirmation email for booking {}", event.bookingId(), e);
        }
    }
}
