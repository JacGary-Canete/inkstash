package com.inkstash;

import com.jayway.jsonpath.JsonPath;
import com.inkstash.payment.PaymentGateway;
import com.inkstash.payment.PaymentGatewayException;
import com.inkstash.payment.XenditGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/** XenditGateway against a mocked HTTP server: no network, no Spring context. */
class XenditGatewayTest {

    private static final String KEY = "xnd_development_dummy_key_for_tests";
    private static final String BASIC_AUTH =
            "Basic " + Base64.getEncoder().encodeToString((KEY + ":").getBytes(StandardCharsets.UTF_8));
    private static final String INVOICES = XenditGateway.BASE_URL + "/v2/invoices";
    private static final String SUCCESS = "http://localhost:5173/payment/return?booking=42";
    private static final String FAILURE = "http://localhost:5173/payment/cancelled?booking=42";

    private MockRestServiceServer server;
    private XenditGateway gateway;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        gateway = new XenditGateway(builder, KEY, 600); // 10-minute hold
    }

    private static String invoiceJson(String id, String status) {
        return """
                {"id":"%s","external_id":"booking-42-x","status":"%s",
                 "invoice_url":"https://checkout-staging.xendit.co/web/%s","amount":30,"unknown_new_field":true}
                """.formatted(id, status, id);
    }

    // ----- create invoice -----

    @Test
    void createSessionSendsTheExpectedInvoiceRequest() {
        server.expect(once(), requestTo(INVOICES))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", BASIC_AUTH))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.external_id").value(startsWith("booking-42-")))
                .andExpect(jsonPath("$.amount").value(30.0))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"amount\":30.00")))
                .andExpect(jsonPath("$.currency").value("PHP"))
                .andExpect(jsonPath("$.description").value("Deposit: Crescent Moth"))
                .andExpect(jsonPath("$.success_redirect_url").value(SUCCESS))
                .andExpect(jsonPath("$.failure_redirect_url").value(FAILURE))
                .andExpect(jsonPath("$.invoice_duration").value(600))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"invoice_duration\":600")))
                .andRespond(withSuccess(invoiceJson("inv_123", "PENDING"), MediaType.APPLICATION_JSON));

        PaymentGateway.Session s = gateway.createSession(3000, "Deposit: Crescent Moth", "booking-42", SUCCESS, FAILURE);

        assertThat(s.id()).isEqualTo("inv_123");
        assertThat(s.checkoutUrl()).isEqualTo("https://checkout-staging.xendit.co/web/inv_123");
        server.verify();
    }

    @ParameterizedTest(name = "{0} centavos -> {1}")
    @CsvSource({"3000, 30.00", "50050, 500.50", "1, 0.01", "123456789, 1234567.89"})
    void amountIsConvertedFromCentavosWithTwoDecimals(long centavos, String expectedPhp) {
        server.expect(requestTo(INVOICES))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"amount\":" + expectedPhp)))
                .andRespond(withSuccess(invoiceJson("inv_1", "PENDING"), MediaType.APPLICATION_JSON));

        gateway.createSession(centavos, "Deposit", "booking-1", SUCCESS, FAILURE);
        server.verify();
    }

    @Test
    void invoiceDurationFollowsTheConfiguredHold() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server15 = MockRestServiceServer.bindTo(builder).build();
        XenditGateway gateway15 = new XenditGateway(builder, KEY, 15 * 60);

        server15.expect(once(), requestTo(INVOICES))
                .andExpect(jsonPath("$.invoice_duration").value(900))
                .andRespond(withSuccess(invoiceJson("inv_1", "PENDING"), MediaType.APPLICATION_JSON));

        gateway15.createSession(3000, "Deposit", "booking-1", SUCCESS, FAILURE);
        server15.verify();
    }

    @Test
    void springConstructorConvertsLockMinutesToSeconds() {
        // The constructor Spring uses; it builds a real client but makes no request here.
        XenditGateway fromConfig = new XenditGateway(KEY, 15);
        assertThat(ReflectionTestUtils.getField(fromConfig, "invoiceDurationSeconds")).isEqualTo(900L);
    }

    @Test
    void nonPositiveHoldFailsClearly() {
        assertThatThrownBy(() -> new XenditGateway(KEY, 0))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.booking.lock-minutes");
    }

    @Test
    void externalIdIsUniquePerAttempt() {
        List<String> externalIds = new ArrayList<>();
        server.expect(times(2), requestTo(INVOICES))
                .andExpect(req -> externalIds.add(
                        JsonPath.read(((MockClientHttpRequest) req).getBodyAsString(), "$.external_id")))
                .andRespond(withSuccess(invoiceJson("inv_1", "PENDING"), MediaType.APPLICATION_JSON));

        gateway.createSession(3000, "Deposit", "booking-42", SUCCESS, FAILURE);
        gateway.createSession(3000, "Deposit", "booking-42", SUCCESS, FAILURE);

        assertThat(externalIds).hasSize(2).doesNotHaveDuplicates().allMatch(id -> id.startsWith("booking-42-"));
    }

    // ----- isPaid -----

    @ParameterizedTest(name = "status {0} -> paid={1}")
    @CsvSource({"PAID, true", "SETTLED, true", "PENDING, false", "EXPIRED, false"})
    void isPaidFollowsInvoiceStatus(String status, boolean expected) {
        server.expect(once(), requestTo(INVOICES + "/inv_123"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", BASIC_AUTH))
                .andRespond(withSuccess(invoiceJson("inv_123", status), MediaType.APPLICATION_JSON));

        assertThat(gateway.isPaid("inv_123")).isEqualTo(expected);
        server.verify();
    }

    // ----- failures -----

    @Test
    void serverErrorBecomesGatewayException() {
        server.expect(requestTo(INVOICES))
                .andRespond(withServerError().body("{\"error_code\":\"SERVER_ERROR\"}")
                        .contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> gateway.createSession(3000, "Deposit", "booking-42", SUCCESS, FAILURE))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("HTTP 500")
                .hasMessageNotContaining(KEY);
    }

    @Test
    void rejectedKeyBecomesGatewayException() {
        server.expect(requestTo(INVOICES + "/inv_123"))
                .andRespond(withUnauthorizedRequest().body("{\"error_code\":\"INVALID_API_KEY\"}"));

        assertThatThrownBy(() -> gateway.isPaid("inv_123"))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("HTTP 401")
                .hasMessageNotContaining(KEY);
    }

    @Test
    void timeoutBecomesGatewayException() {
        server.expect(requestTo(INVOICES))
                .andRespond(req -> { throw new SocketTimeoutException("Read timed out"); });

        assertThatThrownBy(() -> gateway.createSession(3000, "Deposit", "booking-42", SUCCESS, FAILURE))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("unreachable")
                .hasCauseInstanceOf(ResourceAccessException.class);
    }

    @Test
    void responseWithoutInvoiceUrlIsRejected() {
        server.expect(requestTo(INVOICES))
                .andRespond(withSuccess("{\"id\":\"inv_1\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> gateway.createSession(3000, "Deposit", "booking-42", SUCCESS, FAILURE))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("invoice_url");
    }

    @Test
    void missingSecretKeyFailsClearly() {
        assertThatThrownBy(() -> new XenditGateway(RestClient.builder(), "  ", 600))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("XENDIT_SECRET_KEY");
        assertThatThrownBy(() -> new XenditGateway(RestClient.builder(), null, 600))
                .isInstanceOf(IllegalStateException.class);
    }
}
