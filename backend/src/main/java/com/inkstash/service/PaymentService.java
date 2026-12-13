package com.inkstash.service;

import com.inkstash.dto.BookingResponse;
import com.inkstash.model.Booking;
import com.inkstash.model.BookingStatus;
import com.inkstash.model.User;
import com.inkstash.payment.PaymentGateway;
import com.inkstash.repository.BookingRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.RoundingMode;
import java.time.Instant;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final BookingRepository bookings;
    private final PaymentGateway gateway;
    private final PaymentSettlementService settlement;
    private final BookingService bookingService;
    private final String frontendUrl;

    public PaymentService(BookingRepository bookings,
                          PaymentGateway gateway,
                          PaymentSettlementService settlement,
                          BookingService bookingService,
                          @Value("${app.frontend-url}") String frontendUrl) {
        this.bookings = bookings;
        this.gateway = gateway;
        this.settlement = settlement;
        this.bookingService = bookingService;
        this.frontendUrl = frontendUrl;
    }

    /** Opens a checkout session for the booking's deposit and returns where to send the client. */
    @Transactional
    public String startCheckout(User client, Long bookingId) {
        Booking b = requireOwnBooking(client, bookingId);
        if (b.getStatus() != BookingStatus.PENDING_PAYMENT) {
            throw conflict("This booking is not awaiting a deposit");
        }
        if (!b.getLockExpiresAt().isAfter(Instant.now())) {
            throw conflict("Your slot hold has expired. Please book the design again");
        }

        long centavos = b.getDepositAmount().setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
        PaymentGateway.Session session;
        try {
            session = gateway.createSession(
                    centavos,
                    "Deposit: " + b.getDesign().getTitle(),
                    "booking-" + b.getId(),
                    frontendUrl + "/payment/return?booking=" + b.getId(),
                    frontendUrl + "/payment/cancelled?booking=" + b.getId());
        } catch (RuntimeException e) {
            log.warn("Payment gateway failed to create a session for booking {}", b.getId(), e);
            throw gatewayUnavailable();
        }

        b.setCheckoutSessionId(session.id());
        bookings.save(b);
        return session.checkoutUrl();
    }

    /**
     * Called when the client lands back on our site. Asks the gateway (not the
     * browser) whether the session was paid, then settles the booking.
     * Not @Transactional on purpose: markPaid must run in its own transaction.
     */
    public BookingResponse confirmPayment(User client, Long bookingId) {
        Booking b = requireOwnBooking(client, bookingId);

        if (b.getStatus() != BookingStatus.CONFIRMED && b.getStatus() != BookingStatus.COMPLETED) {
            if (b.getCheckoutSessionId() == null) {
                throw conflict("No payment has been started for this booking");
            }
            boolean paid;
            try {
                paid = gateway.isPaid(b.getCheckoutSessionId());
            } catch (RuntimeException e) {
                log.warn("Payment gateway failed to report status for booking {}", bookingId, e);
                throw gatewayUnavailable();
            }
            if (!paid) {
                throw conflict("The payment has not been completed yet");
            }
            if (!settlement.markPaid(bookingId)) {
                throw conflict("Your payment was received, but the booking could not be confirmed because "
                        + "it was cancelled or the slot was taken after your hold ran out. "
                        + "Please contact the artist about a refund");
            }
        }
        return bookingService.getForClient(client, bookingId);
    }

    private Booking requireOwnBooking(User client, Long bookingId) {
        Booking b = bookings.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        if (client == null || !b.getClient().getId().equals(client.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only access your own bookings");
        }
        return b;
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    /** The provider's own error stays in the server log; the client gets a plain message. */
    private static ResponseStatusException gatewayUnavailable() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                "The payment provider is unavailable right now. Please try again in a moment");
    }
}
