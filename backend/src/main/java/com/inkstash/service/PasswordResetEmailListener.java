package com.inkstash.service;

import com.inkstash.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends the reset email only after the token is committed (so the link works when
 * it arrives) and off the request thread (so the response time does not depend
 * on the mail server).
 */
@Component
public class PasswordResetEmailListener {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetEmailListener.class);

    private final UserRepository users;
    private final EmailService email;

    public PasswordResetEmailListener(UserRepository users, EmailService email) {
        this.users = users;
        this.email = email;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPasswordResetRequested(PasswordResetRequestedEvent event) {
        try {
            users.findById(event.userId()).ifPresentOrElse(
                    user -> email.sendPasswordReset(user, event.resetUrl()),
                    () -> log.warn("User {} not found; no reset email sent", event.userId()));
        } catch (RuntimeException e) {
            log.warn("Could not prepare password reset email for user {}: {}", event.userId(), e.toString());
        }
    }
}
