package com.inkstash;

import com.inkstash.model.*;
import com.inkstash.payment.PaymentGateway;
import com.inkstash.payment.PaymentGatewayException;
import com.inkstash.repository.*;
import com.inkstash.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * POST /api/webhooks/xendit with payments.provider=xendit. The gateway is a mock
 * standing in for the Xendit API (its HTTP calls are covered in XenditGatewayTest),
 * so these tests control what "Xendit says" when the webhook re-checks the invoice.
 */
@SpringBootTest(properties = {
        "payments.provider=xendit",
        "xendit.secret-key=xnd_development_dummy_key_for_tests",
        "xendit.callback-token=good-callback-token",
        "spring.datasource.url=jdbc:h2:mem:inkstash_xendit_webhook;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class XenditWebhookTest {

    private static final String INVOICE = "inv_6789abcdef";

    @MockitoBean PaymentGateway gateway;

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired ArtistProfileRepository profiles;
    @Autowired FlashDesignRepository designs;
    @Autowired BookingRepository bookings;
    @Autowired JwtService jwt;

    FlashDesign design;
    Booking booking;

    @BeforeEach
    void setUp() {
        PaymentTestData data = new PaymentTestData(users, profiles, designs, bookings, jwt);
        data.clear();
        User artist = data.user(Role.ARTIST);
        User client = data.user(Role.CLIENT);
        design = data.design(artist);
        booking = data.pendingBooking(client, design);
        booking.setCheckoutSessionId(INVOICE);
        booking = bookings.save(booking);
    }

    private ResultActions webhook(String token, String body) throws Exception {
        MockHttpServletRequestBuilder req = post("/api/webhooks/xendit")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (token != null) req.header("x-callback-token", token);
        return mvc.perform(req);
    }

    private static String paidCallback(String invoiceId) {
        return """
                {"id":"%s","external_id":"booking-1-abc","status":"PAID","amount":500,"currency":"PHP"}
                """.formatted(invoiceId);
    }

    private Booking reload() {
        return bookings.findById(booking.getId()).orElseThrow();
    }

    @Test
    void goodTokenAndPaidInvoiceConfirmsTheBooking() throws Exception {
        when(gateway.isPaid(INVOICE)).thenReturn(true);

        webhook("good-callback-token", paidCallback(INVOICE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("confirmed"));

        verify(gateway).isPaid(INVOICE); // re-verified with the API, body not trusted
        assertThat(reload().getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(reload().getPaidAt()).isNotNull();
        assertThat(designs.findById(design.getId()).orElseThrow().isAvailable()).isFalse();
    }

    @Test
    void repeatedWebhookIsIdempotent() throws Exception {
        when(gateway.isPaid(INVOICE)).thenReturn(true);

        webhook("good-callback-token", paidCallback(INVOICE)).andExpect(status().isOk());
        Instant firstPaidAt = reload().getPaidAt();
        webhook("good-callback-token", paidCallback(INVOICE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("confirmed"));

        assertThat(reload().getPaidAt()).isEqualTo(firstPaidAt);
    }

    @Test
    void badTokenIsRejectedWithoutTouchingAnything() throws Exception {
        webhook("wrong-token", paidCallback(INVOICE))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid callback token"));

        verify(gateway, never()).isPaid(any());
        assertThat(reload().getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
    }

    @Test
    void missingTokenIsRejected() throws Exception {
        webhook(null, paidCallback(INVOICE)).andExpect(status().isUnauthorized());

        verify(gateway, never()).isPaid(any());
        assertThat(reload().getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
    }

    @Test
    void unknownInvoiceIsIgnoredWithoutError() throws Exception {
        webhook("good-callback-token", paidCallback("inv_does_not_exist"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ignored"));

        verify(gateway, never()).isPaid(any());
        assertThat(reload().getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
    }

    @Test
    void forgedPaidBodyIsIgnoredWhenXenditSaysUnpaid() throws Exception {
        when(gateway.isPaid(INVOICE)).thenReturn(false);

        webhook("good-callback-token", paidCallback(INVOICE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ignored"));

        assertThat(reload().getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        assertThat(designs.findById(design.getId()).orElseThrow().isAvailable()).isTrue();
    }

    @Test
    void xenditUnreachableAsksForRetry() throws Exception {
        when(gateway.isPaid(INVOICE)).thenThrow(new PaymentGatewayException("Xendit get invoice failed: provider unreachable"));

        webhook("good-callback-token", paidCallback(INVOICE))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Could not verify payment, please retry"));

        assertThat(reload().getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
    }

    @Test
    void bodyWithoutIdOrNotJsonIsA400() throws Exception {
        webhook("good-callback-token", "{\"status\":\"PAID\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing invoice id"));
        webhook("good-callback-token", "not json at all")
                .andExpect(status().isBadRequest());

        verify(gateway, never()).isPaid(any());
    }

    @Test
    void webhookNeedsNoLogin() throws Exception {
        // No auth cookie anywhere above; this makes the point explicit for an unknown id.
        webhook("good-callback-token", paidCallback("inv_x")).andExpect(status().isOk());
    }
}
