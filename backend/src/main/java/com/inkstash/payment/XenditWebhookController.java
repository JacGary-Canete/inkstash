package com.inkstash.payment;

import com.inkstash.model.Booking;
import com.inkstash.repository.BookingRepository;
import com.inkstash.service.PaymentSettlementService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Optional;

/**
 * Xendit invoice callback. Confirms the booking even if the client never comes
 * back to our return page. The body is never trusted: payment is re-checked with
 * the Xendit API (isPaid) before settling.
 *
 * Status codes: 401 bad token, 400 no invoice id, 503 could not verify (Xendit
 * retries), 200 otherwise (including unknown invoices, so Xendit stops retrying).
 */
@RestController
@RequestMapping("/api/webhooks/xendit")
@ConditionalOnProperty(name = "payments.provider", havingValue = "xendit")
public class XenditWebhookController {

    private static final Logger log = LoggerFactory.getLogger(XenditWebhookController.class);

    private final PaymentGateway gateway;
    private final BookingRepository bookings;
    private final PaymentSettlementService settlement;
    private final byte[] expectedToken;

    public XenditWebhookController(PaymentGateway gateway,
                                   BookingRepository bookings,
                                   PaymentSettlementService settlement,
                                   @Value("${xendit.callback-token:}") String callbackToken) {
        this.gateway = gateway;
        this.bookings = bookings;
        this.settlement = settlement;
        this.expectedToken = callbackToken == null || callbackToken.isBlank()
                ? null : callbackToken.trim().getBytes(StandardCharsets.UTF_8);
        if (expectedToken == null) {
            log.warn("XENDIT_CALLBACK_TOKEN is not set: webhook callers are not authenticated "
                    + "(payments are still re-verified with the Xendit API)");
        }
    }

    @PostMapping
    public ResponseEntity<Map<String, String>> handle(
            @RequestHeader(value = "x-callback-token", required = false) String token,
            @RequestBody(required = false) Map<String, Object> body) {

        if (!tokenMatches(token)) {
            log.warn("Rejected Xendit webhook: missing or wrong x-callback-token");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Invalid callback token"));
        }

        Object rawId = body == null ? null : body.get("id");
        if (!(rawId instanceof String invoiceId) || invoiceId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Missing invoice id"));
        }

        Optional<Booking> booking = bookings.findByCheckoutSessionId(invoiceId);
        if (booking.isEmpty()) {
            log.info("Xendit webhook for unknown invoice {}; ignored", invoiceId);
            return ResponseEntity.ok(Map.of("status", "ignored"));
        }
        Long bookingId = booking.get().getId();

        try {
            if (!gateway.isPaid(invoiceId)) {
                log.info("Xendit webhook for invoice {} (booking {}): not paid according to Xendit; ignored",
                        invoiceId, bookingId);
                return ResponseEntity.ok(Map.of("status", "ignored"));
            }
        } catch (RuntimeException e) {
            log.warn("Could not verify Xendit invoice {} (booking {}); asking Xendit to retry: {}",
                    invoiceId, bookingId, e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("message", "Could not verify payment, please retry"));
        }

        try {
            if (settlement.markPaid(bookingId)) {
                log.info("Booking {} confirmed by Xendit webhook (invoice {})", bookingId, invoiceId);
                return ResponseEntity.ok(Map.of("status", "confirmed"));
            }
            log.warn("Invoice {} is paid but booking {} could not be confirmed (cancelled or slot taken): refund needed",
                    invoiceId, bookingId);
            return ResponseEntity.ok(Map.of("status", "not_confirmed"));
        } catch (RuntimeException e) {
            log.error("Settling booking {} from Xendit webhook failed", bookingId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("message", "Webhook processing failed"));
        }
    }

    /** No token configured: accept (payment is still re-verified). Otherwise constant-time compare. */
    private boolean tokenMatches(String token) {
        if (expectedToken == null) return true;
        if (token == null) return false;
        return MessageDigest.isEqual(expectedToken, token.trim().getBytes(StandardCharsets.UTF_8));
    }
}
