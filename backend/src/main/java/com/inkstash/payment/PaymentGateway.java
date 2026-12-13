package com.inkstash.payment;

/**
 * A hosted-checkout payment provider. The app creates a session, sends the
 * client to the provider's checkout page, and later asks whether it was paid.
 * Exactly one implementation is active, chosen by the payments.provider property.
 */
public interface PaymentGateway {

    record Session(String id, String checkoutUrl) {}

    /**
     * @param amountCentavos amount to charge, in centavos (PHP 1.00 = 100)
     * @param name           line-item name shown on the checkout page
     * @param reference      our own reference for the payment, e.g. "booking-42"
     * @param successUrl     where the provider sends the client after paying
     * @param cancelUrl      where the provider sends the client if they back out
     */
    Session createSession(long amountCentavos, String name, String reference,
                          String successUrl, String cancelUrl);

    /** Asks the provider whether the session has been paid. Never trust the browser for this. */
    boolean isPaid(String sessionId);
}
