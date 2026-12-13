package com.inkstash.payment;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.net.URI;

import static org.springframework.web.util.HtmlUtils.htmlEscape;

/** The sandbox provider's hosted checkout page. Public, like a real provider's page. */
@RestController
@RequestMapping("/api/sandbox/checkout")
@ConditionalOnProperty(name = "payments.provider", havingValue = "sandbox")
public class SandboxCheckoutController {

    private final SandboxGateway gateway;

    public SandboxCheckoutController(SandboxGateway gateway) {
        this.gateway = gateway;
    }

    @GetMapping(value = "/{id}", produces = MediaType.TEXT_HTML_VALUE)
    public String checkoutPage(@PathVariable String id) {
        SandboxGateway.SandboxSession s = gateway.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Checkout session not found"));
        String amount = "PHP " + BigDecimal.valueOf(s.amountCentavos(), 2).toPlainString();
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head><meta charset="utf-8"><title>Sandbox checkout</title></head>
                <body style="font-family:system-ui,sans-serif;background:#111;color:#f5f5f5;display:flex;justify-content:center;padding:3rem">
                  <div style="background:#18181b;border:1px solid #2e2e32;border-radius:8px;padding:1.5rem;max-width:420px;width:100%%">
                    <p style="color:#fbbf24;margin-top:0">SANDBOX: no real money is charged</p>
                    <h2>%s</h2>
                    <p style="color:#a1a1aa">Reference: %s</p>
                    <p style="font-size:1.4rem"><strong>%s</strong></p>
                    <a href="/api/sandbox/checkout/%s/pay"
                       style="display:inline-block;padding:0.55rem 1rem;border-radius:6px;background:#e11d48;color:#fff;text-decoration:none">Pay</a>
                    <a href="%s" style="margin-left:1rem;color:#a1a1aa">Cancel</a>
                  </div>
                </body>
                </html>
                """.formatted(htmlEscape(s.name()), htmlEscape(s.reference()), htmlEscape(amount),
                htmlEscape(s.id()), htmlEscape(s.cancelUrl()));
    }

    @GetMapping("/{id}/pay")
    public ResponseEntity<Void> pay(@PathVariable String id) {
        SandboxGateway.SandboxSession s = gateway.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Checkout session not found"));
        gateway.pay(id);
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(s.successUrl())).build();
    }
}
