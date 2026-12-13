package com.inkstash.service;

import com.inkstash.model.ArtistProfile;
import com.inkstash.model.Booking;
import com.inkstash.model.User;
import com.inkstash.repository.ArtistProfileRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Booking confirmation and password reset emails. Never throws: a mail problem must not affect
 * payments. With MAIL_USERNAME empty, mail is disabled and emails are only logged.
 */
@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);
    private static final DateTimeFormatter WHEN =
            DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy 'at' h:mm a", Locale.ENGLISH);

    private final JavaMailSender mailSender;
    private final ArtistProfileRepository profiles;
    private final boolean enabled;
    private final String from;

    public EmailService(JavaMailSender mailSender,
                        ArtistProfileRepository profiles,
                        @Value("${spring.mail.username:}") String username,
                        @Value("${app.mail.from:}") String from) {
        this.mailSender = mailSender;
        this.profiles = profiles;
        this.enabled = username != null && !username.isBlank();
        this.from = (from == null || from.isBlank()) ? username : from;
        if (!enabled) {
            log.info("Mail is disabled (MAIL_USERNAME not set); emails will only be logged");
        }
    }

    /** Sends one email to the client and one to the artist. Each is attempted independently. */
    public void sendBookingConfirmation(Booking b) {
        User client = b.getClient();
        User artist = b.getArtist();
        String studio = profiles.findByUserId(artist.getId())
                .map(ArtistProfile::getStudioName)
                .filter(s -> !s.isBlank())
                .orElse(null);
        String when = b.getStartTime().format(WHEN);
        String design = b.getDesign().getTitle();

        String clientBody = """
                Hi %s,

                Your InkStash booking is confirmed.

                Design: %s
                Artist: %s%s
                Date and time: %s
                Price: %s
                Deposit paid: %s

                Please note: the deposit is non-refundable.

                See you at the studio!
                InkStash
                """.formatted(client.getFullName(), design, artist.getFullName(),
                studio != null ? " (" + studio + ")" : "", when,
                php(b.getPrice()), php(b.getDepositAmount()));

        String artistBody = """
                Hi %s,

                A client has paid the deposit and their booking is confirmed.

                Client: %s <%s>
                Design: %s
                Date and time: %s
                Deposit received: %s

                InkStash
                """.formatted(artist.getFullName(), client.getFullName(), client.getEmail(),
                design, when, php(b.getDepositAmount()));

        send("booking " + b.getId(), client.getEmail(), "Your InkStash booking is confirmed: " + design, clientBody);
        send("booking " + b.getId(), artist.getEmail(), "New confirmed booking: " + design, artistBody);
    }

    /** Emails the password reset link. When mail is disabled the link is only logged. */
    public void sendPasswordReset(User user, String url) {
        String body = """
                Hi %s,

                We received a request to reset the password for your InkStash account.
                Open this link to choose a new password:

                %s

                The link works once and expires shortly. If you did not ask for this,
                you can ignore this email; your password will not change.

                InkStash
                """.formatted(user.getFullName(), url);
        send("password reset", user.getEmail(), "Reset your InkStash password", body);
    }

    private void send(String what, String to, String subject, String body) {
        if (!enabled) {
            log.info("[mail disabled] {} email to {}\nSubject: {}\n{}", what, to, subject, body);
            return;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(from);
            msg.setTo(to);
            msg.setSubject(subject);
            msg.setText(body);
            mailSender.send(msg);
            log.info("Sent {} email to {}", what, to);
        } catch (RuntimeException e) {
            // Bad credentials, timeouts, server down: log and move on.
            log.warn("Could not send {} email to {}: {}", what, to, e.toString());
        }
    }

    private static String php(BigDecimal amount) {
        return String.format(Locale.ENGLISH, "PHP %,.2f", amount);
    }
}
