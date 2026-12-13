package com.inkstash.payment;

/**
 * The payment provider could not be reached or returned an error. The message is
 * for server logs only; PaymentService turns this into a generic 502 for the client.
 */
public class PaymentGatewayException extends RuntimeException {
    public PaymentGatewayException(String message) {
        super(message);
    }

    public PaymentGatewayException(String message, Throwable cause) {
        super(message, cause);
    }
}
