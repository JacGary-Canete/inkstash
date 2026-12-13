package com.inkstash;

import com.jayway.jsonpath.JsonPath;
import com.inkstash.model.*;
import com.inkstash.repository.*;
import com.inkstash.security.JwtService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end payment flow through the real security filter chain, the sandbox
 * gateway and an in-memory H2 database (see src/test/resources/application.properties).
 * No test-level transaction: settlement runs in its own transactions, as in production.
 */
@SpringBootTest(properties = "payments.provider=sandbox")
@AutoConfigureMockMvc
class PaymentFlowTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired ArtistProfileRepository profiles;
    @Autowired FlashDesignRepository designs;
    @Autowired BookingRepository bookings;
    @Autowired JwtService jwt;

    PaymentTestData data;
    User artist;
    User client;
    FlashDesign design;

    @BeforeEach
    void setUp() {
        data = new PaymentTestData(users, profiles, designs, bookings, jwt);
        data.clear();
        artist = data.user(Role.ARTIST);
        client = data.user(Role.CLIENT);
        design = data.design(artist);
    }

    // ----- helpers -----

    private ResultActions checkout(Long bookingId, User as) throws Exception {
        var req = post("/api/client/bookings/{id}/checkout", bookingId);
        if (as != null) req.cookie(new Cookie("inkstash_token", data.token(as)));
        return mvc.perform(req);
    }

    private ResultActions confirm(Long bookingId, User as) throws Exception {
        return mvc.perform(post("/api/client/bookings/{id}/confirm-payment", bookingId)
                .cookie(new Cookie("inkstash_token", data.token(as))));
    }

    /** Starts checkout and returns the sandbox session id (last segment of checkoutUrl). */
    private String startCheckout(Booking b) throws Exception {
        String body = checkout(b.getId(), client).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.checkoutUrl");
        return url.substring(url.lastIndexOf('/') + 1);
    }

    /** Clicks "Pay" on the sandbox page, exactly as the browser would (no login needed). */
    private void payInSandbox(String sessionId, Long bookingId) throws Exception {
        mvc.perform(get("/api/sandbox/checkout/{id}/pay", sessionId))
                .andExpect(status().isFound())
                .andExpect(header().string("Location",
                        "http://localhost:5173/payment/return?booking=" + bookingId));
    }

    // ----- valid flow -----

    @Test
    void clientCanCheckoutPayAndConfirm() throws Exception {
        Booking b = data.pendingBooking(client, design);

        checkout(b.getId(), client)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkoutUrl",
                        startsWith("http://localhost:8080/api/sandbox/checkout/sbx_")));

        Booking afterCheckout = bookings.findById(b.getId()).orElseThrow();
        assertThat(afterCheckout.getCheckoutSessionId()).startsWith("sbx_");
        assertThat(afterCheckout.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);

        payInSandbox(afterCheckout.getCheckoutSessionId(), b.getId());

        confirm(b.getId(), client)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paidAt", notNullValue()));

        Booking saved = bookings.findById(b.getId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(saved.getPaidAt()).isNotNull();
        assertThat(designs.findById(design.getId()).orElseThrow().isAvailable())
                .as("FR-003: a paid design leaves the catalog").isFalse();
    }

    @Test
    void confirmPaymentTwiceIsIdempotent() throws Exception {
        Booking b = data.pendingBooking(client, design);
        payInSandbox(startCheckout(b), b.getId());

        String first = confirm(b.getId(), client).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn().getResponse().getContentAsString();
        String second = confirm(b.getId(), client).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn().getResponse().getContentAsString();

        String firstPaidAt = JsonPath.read(first, "$.paidAt");
        String secondPaidAt = JsonPath.read(second, "$.paidAt");
        assertThat(secondPaidAt).as("paidAt is not overwritten").isEqualTo(firstPaidAt);
        assertThat(bookings.findById(b.getId()).orElseThrow().getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void confirmBeforePayingReturns409AndLeavesBookingPending() throws Exception {
        Booking b = data.pendingBooking(client, design);
        startCheckout(b);

        confirm(b.getId(), client)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The payment has not been completed yet"));

        assertThat(bookings.findById(b.getId()).orElseThrow().getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        assertThat(designs.findById(design.getId()).orElseThrow().isAvailable()).isTrue();
    }

    // ----- access control -----

    @Test
    void unauthenticatedCheckoutIsRejected() throws Exception {
        Booking b = data.pendingBooking(client, design);

        // SecurityConfig sets no authentication entry point (no httpBasic/formLogin),
        // so Spring Security falls back to 403 Forbidden rather than 401.
        checkout(b.getId(), null).andExpect(status().isForbidden());

        assertThat(bookings.findById(b.getId()).orElseThrow().getCheckoutSessionId()).isNull();
    }

    @Test
    void otherClientCannotCheckoutSomeoneElsesBooking() throws Exception {
        Booking b = data.pendingBooking(client, design);
        User stranger = data.user(Role.CLIENT);

        checkout(b.getId(), stranger)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You can only access your own bookings"));

        assertThat(bookings.findById(b.getId()).orElseThrow().getCheckoutSessionId()).isNull();
    }

    @Test
    void artistCannotCheckout() throws Exception {
        Booking b = data.pendingBooking(client, design);

        checkout(b.getId(), artist).andExpect(status().isForbidden());

        assertThat(bookings.findById(b.getId()).orElseThrow().getCheckoutSessionId()).isNull();
    }

    // ----- booking state -----

    @Test
    void checkoutOnMissingBookingReturns404() throws Exception {
        checkout(999_999L, client)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Booking not found"));
    }

    @Test
    void checkoutOnExpiredHoldReturns409() throws Exception {
        Booking b = data.booking(client, design, BookingStatus.PENDING_PAYMENT, Instant.now().minusSeconds(60));

        checkout(b.getId(), client)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("hold has expired")));

        assertThat(bookings.findById(b.getId()).orElseThrow().getCheckoutSessionId()).isNull();
    }

    @Test
    void checkoutOnBookingMarkedExpiredReturns409() throws Exception {
        Booking b = data.booking(client, design, BookingStatus.EXPIRED, Instant.now().minusSeconds(60));

        checkout(b.getId(), client)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This booking is not awaiting a deposit"));
    }

    @Test
    void checkoutOnConfirmedBookingReturns409() throws Exception {
        Booking b = data.booking(client, design, BookingStatus.CONFIRMED, Instant.now().plusSeconds(600));

        checkout(b.getId(), client)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This booking is not awaiting a deposit"));
    }

    // ----- sandbox page -----

    @Test
    void sandboxPageIsPublicAndEscapesTheTitle() throws Exception {
        Booking b = data.pendingBooking(client, design);
        String sessionId = startCheckout(b);

        String html = mvc.perform(get("/api/sandbox/checkout/{id}", sessionId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("Moth &lt;b&gt;&amp; dagger&lt;/b&gt;").doesNotContain("<b>");
        assertThat(html).contains("PHP 500.00");
    }

    @Test
    void unknownSandboxSessionReturns404() throws Exception {
        mvc.perform(get("/api/sandbox/checkout/{id}", "sbx_does_not_exist"))
                .andExpect(status().isNotFound());
    }
}
