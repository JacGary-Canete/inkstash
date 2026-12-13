package com.inkstash;

import com.inkstash.model.*;
import com.inkstash.payment.PaymentGateway;
import com.inkstash.repository.*;
import com.inkstash.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

/**
 * What a real client sees when the payment provider fails. Runs a real server on
 * a random port (MockMvc would rethrow the exception instead of producing the
 * HTTP error response). payments.provider matches no real gateway, so the mock
 * below is the only PaymentGateway bean.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "payments.provider=failing-test-gateway",
                "spring.datasource.url=jdbc:h2:mem:inkstash_gateway_failure;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
        })
class PaymentGatewayFailureTest {

    private static final String INTERNAL_DETAIL = "connect timed out to provider-internal-host:443";

    @LocalServerPort int port;
    @MockitoBean PaymentGateway gateway;

    @Autowired UserRepository users;
    @Autowired ArtistProfileRepository profiles;
    @Autowired FlashDesignRepository designs;
    @Autowired BookingRepository bookings;
    @Autowired JwtService jwt;

    PaymentTestData data;

    @BeforeEach
    void setUp() {
        data = new PaymentTestData(users, profiles, designs, bookings, jwt);
        data.clear();
    }

    private static final String FRIENDLY_MESSAGE =
            "The payment provider is unavailable right now. Please try again in a moment";

    private HttpResponse<String> post(String path, User as) throws Exception {
        return HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Cookie", "inkstash_token=" + data.token(as))
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static void assertCleanGatewayError(HttpResponse<String> res) {
        assertThat(res.statusCode()).as("502 Bad Gateway").isEqualTo(502);
        assertThat(res.headers().firstValue("Content-Type").orElse("")).contains("application/json");
        assertThat(res.body())
                .contains("\"message\":\"" + FRIENDLY_MESSAGE + "\"")
                .as("no stack trace or internal detail leaks to the client")
                .doesNotContain("Exception")
                .doesNotContain("\tat ")
                .doesNotContain("trace")
                .doesNotContain(INTERNAL_DETAIL);
    }

    @Test
    void checkoutGatewayFailureReturnsCleanJsonAndLeavesBookingPending() throws Exception {
        when(gateway.createSession(anyLong(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException(INTERNAL_DETAIL));

        User artist = data.user(Role.ARTIST);
        User client = data.user(Role.CLIENT);
        Booking b = data.pendingBooking(client, data.design(artist));

        assertCleanGatewayError(post("/api/client/bookings/" + b.getId() + "/checkout", client));

        Booking after = bookings.findById(b.getId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        assertThat(after.getCheckoutSessionId()).isNull();
    }

    @Test
    void confirmGatewayFailureReturnsCleanJsonAndLeavesBookingPending() throws Exception {
        when(gateway.isPaid(any())).thenThrow(new IllegalStateException(INTERNAL_DETAIL));

        User artist = data.user(Role.ARTIST);
        User client = data.user(Role.CLIENT);
        FlashDesign design = data.design(artist);
        Booking b = data.pendingBooking(client, design);
        b.setCheckoutSessionId("sess_from_earlier_checkout");
        bookings.save(b);

        assertCleanGatewayError(post("/api/client/bookings/" + b.getId() + "/confirm-payment", client));

        Booking after = bookings.findById(b.getId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        assertThat(after.getPaidAt()).isNull();
        assertThat(designs.findById(design.getId()).orElseThrow().isAvailable()).isTrue();
    }

    @Test
    void errorsHandledBySpringBootAreNotMaskedAs403() throws Exception {
        // A non-numeric id is turned into a 400 by Spring through the /error forward,
        // the same path every untranslated exception takes. Before the SecurityConfig
        // fix that forward was re-blocked and the client saw a bare 403.
        User client = data.user(Role.CLIENT);

        HttpResponse<String> res = post("/api/client/bookings/not-a-number/checkout", client);

        assertThat(res.statusCode()).isEqualTo(400);
        assertThat(res.headers().firstValue("Content-Type").orElse("")).contains("application/json");
        assertThat(res.body()).doesNotContain("\tat ").doesNotContain("trace");
    }
}
