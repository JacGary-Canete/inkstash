package com.inkstash.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Xendit hosted invoices (https://developers.xendit.co/api-reference/#create-invoice).
 * Active when payments.provider=xendit. The secret key comes only from
 * XENDIT_SECRET_KEY and is never logged.
 */
@Component
@ConditionalOnProperty(name = "payments.provider", havingValue = "xendit")
public class XenditGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(XenditGateway.class);

    public static final String BASE_URL = "https://api.xendit.co";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_MAP =
            new ParameterizedTypeReference<>() {};

    private final RestClient http;
    private final long invoiceDurationSeconds;

    /**
     * Used by Spring: real HTTP with 5s connect / 10s read timeouts. Invoices expire
     * after the booking hold length, so Xendit stops taking payment when the hold ends.
     */
    @Autowired
    public XenditGateway(@Value("${xendit.secret-key:}") String secretKey,
                         @Value("${app.booking.lock-minutes}") int lockMinutes) {
        this(RestClient.builder().requestFactory(timeoutRequestFactory()), secretKey, lockMinutes * 60L);
    }

    /** Lets tests supply a builder bound to MockRestServiceServer. */
    public XenditGateway(RestClient.Builder builder, String secretKey, long invoiceDurationSeconds) {
        if (secretKey == null || secretKey.isBlank()) {
            throw new IllegalStateException(
                    "payments.provider=xendit but XENDIT_SECRET_KEY is not set. "
                            + "Set it in the environment, or use PAYMENTS_PROVIDER=sandbox.");
        }
        if (invoiceDurationSeconds <= 0) {
            throw new IllegalStateException("Invoice duration must be positive; check app.booking.lock-minutes");
        }
        this.invoiceDurationSeconds = invoiceDurationSeconds;
        String key = secretKey.trim();
        this.http = builder
                .baseUrl(BASE_URL)
                .defaultHeaders(h -> h.setBasicAuth(key, "")) // key as username, empty password
                .build();
        log.info("Xendit payment gateway active ({} key)",
                key.startsWith("xnd_production_") ? "LIVE" : key.startsWith("xnd_development_") ? "TEST" : "unrecognised");
    }

    private static SimpleClientHttpRequestFactory timeoutRequestFactory() {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(CONNECT_TIMEOUT);
        f.setReadTimeout(READ_TIMEOUT);
        return f;
    }

    @Override
    public Session createSession(long amountCentavos, String name, String reference,
                                 String successUrl, String cancelUrl) {
        if (amountCentavos <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("external_id", reference + "-" + UUID.randomUUID()); // unique per attempt
        body.put("amount", BigDecimal.valueOf(amountCentavos, 2));     // 3000 centavos -> 30.00
        body.put("currency", "PHP");
        body.put("description", name);
        body.put("success_redirect_url", successUrl);
        body.put("failure_redirect_url", cancelUrl);
        body.put("invoice_duration", invoiceDurationSeconds);         // seconds; matches the booking hold

        Map<String, Object> res = call("create invoice", () -> http.post()
                .uri("/v2/invoices")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JSON_MAP));

        String id = text(res, "id");
        String url = text(res, "invoice_url");
        if (id == null || url == null) {
            log.warn("Xendit create invoice returned no id/invoice_url for {}", reference);
            throw new PaymentGatewayException("Xendit create invoice response is missing id or invoice_url");
        }
        return new Session(id, url);
    }

    @Override
    public boolean isPaid(String sessionId) {
        Map<String, Object> res = call("get invoice", () -> http.get()
                .uri("/v2/invoices/{id}", sessionId)
                .retrieve()
                .body(JSON_MAP));
        String status = text(res, "status");
        return "PAID".equals(status) || "SETTLED".equals(status);
    }

    /** Runs a request; any network or HTTP error is logged and becomes a PaymentGatewayException. */
    private <T> T call(String what, Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            log.warn("Xendit {} failed: HTTP {} {}", what, e.getStatusCode().value(),
                    abbreviate(e.getResponseBodyAsString()));
            throw new PaymentGatewayException("Xendit " + what + " failed with HTTP " + e.getStatusCode().value(), e);
        } catch (RestClientException e) {
            log.warn("Xendit {} failed: {}", what, e.getMessage());
            throw new PaymentGatewayException("Xendit " + what + " failed: provider unreachable", e);
        }
    }

    private static String text(Map<String, Object> map, String key) {
        Object v = map == null ? null : map.get(key);
        return v instanceof String s && !s.isBlank() ? s : null;
    }

    private static String abbreviate(String s) {
        if (s == null) return "";
        return s.length() <= 300 ? s : s.substring(0, 300) + "...";
    }
}
