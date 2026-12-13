package com.inkstash.payment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simulated provider for development and demos. Sessions live in memory, so they
 * are lost when the backend restarts. No money moves and no keys are needed.
 */
@Component
@ConditionalOnProperty(name = "payments.provider", havingValue = "sandbox")
public class SandboxGateway implements PaymentGateway {

    /** What the fake checkout page needs to show. */
    public record SandboxSession(String id, long amountCentavos, String name, String reference,
                                 String successUrl, String cancelUrl) {}

    private final Map<String, SandboxSession> sessions = new ConcurrentHashMap<>();
    private final Map<String, Boolean> paid = new ConcurrentHashMap<>();
    private final String backendUrl;

    public SandboxGateway(@Value("${app.backend-url}") String backendUrl) {
        this.backendUrl = backendUrl;
    }

    @Override
    public Session createSession(long amountCentavos, String name, String reference,
                                 String successUrl, String cancelUrl) {
        if (amountCentavos <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
        String id = "sbx_" + UUID.randomUUID().toString().replace("-", "");
        sessions.put(id, new SandboxSession(id, amountCentavos, name, reference, successUrl, cancelUrl));
        return new Session(id, backendUrl + "/api/sandbox/checkout/" + id);
    }

    @Override
    public boolean isPaid(String sessionId) {
        return paid.getOrDefault(sessionId, false);
    }

    Optional<SandboxSession> find(String id) {
        return Optional.ofNullable(sessions.get(id));
    }

    /** Simulates the client completing payment on the provider's page. */
    void pay(String id) {
        if (sessions.containsKey(id)) {
            paid.put(id, true);
        }
    }
}
