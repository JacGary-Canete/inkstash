package com.inkstash;

import com.jayway.jsonpath.JsonPath;
import com.inkstash.model.*;
import com.inkstash.repository.*;
import com.inkstash.security.JwtService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Booking confirmation emails. Mail is switched on here (a dummy username) but
 * JavaMailSender is a Mockito mock, so nothing is really sent. Emails go out on
 * a background thread after commit, so checks wait with Mockito's timeout()/after().
 */
@SpringBootTest(properties = {
        "payments.provider=sandbox",
        "spring.mail.username=sender@inkstash.test",
        "app.mail.from=noreply@inkstash.test",
        "spring.datasource.url=jdbc:h2:mem:inkstash_email;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class BookingEmailTest {

    private static final long WAIT_MS = 5_000;

    @MockitoBean JavaMailSender mailSender;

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
    Booking booking;

    @BeforeEach
    void setUp() {
        data = new PaymentTestData(users, profiles, designs, bookings, jwt);
        data.clear();
        artist = data.user(Role.ARTIST);
        client = data.user(Role.CLIENT);
        design = data.design(artist);
        booking = data.pendingBooking(client, design);
    }

    /** Checkout, click Pay on the sandbox page, then hit confirm-payment. */
    private ResultActions payAndConfirm() throws Exception {
        Cookie auth = new Cookie("inkstash_token", data.token(client));
        String body = mvc.perform(post("/api/client/bookings/{id}/checkout", booking.getId()).cookie(auth))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.checkoutUrl");
        mvc.perform(get("/api/sandbox/checkout/{id}/pay", url.substring(url.lastIndexOf('/') + 1)))
                .andExpect(status().isFound());
        return confirm();
    }

    private ResultActions confirm() throws Exception {
        return mvc.perform(post("/api/client/bookings/{id}/confirm-payment", booking.getId())
                .cookie(new Cookie("inkstash_token", data.token(client))));
    }

    @Test
    void confirmationSendsOneEmailToClientAndOneToArtist() throws Exception {
        payAndConfirm().andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(WAIT_MS).times(2)).send(sent.capture());
        verify(mailSender, after(500).times(2)).send(any(SimpleMailMessage.class));

        List<SimpleMailMessage> msgs = sent.getAllValues();
        SimpleMailMessage toClient = msgs.stream()
                .filter(m -> m.getTo()[0].equals(client.getEmail())).findFirst().orElseThrow();
        SimpleMailMessage toArtist = msgs.stream()
                .filter(m -> m.getTo()[0].equals(artist.getEmail())).findFirst().orElseThrow();

        assertThat(toClient.getFrom()).isEqualTo("noreply@inkstash.test");
        assertThat(toClient.getText())
                .contains(design.getTitle(), artist.getFullName(), "Test Studio",
                        "Price: PHP 2,500.00", "Deposit paid: PHP 500.00", "non-refundable");
        assertThat(toArtist.getText())
                .contains(client.getFullName(), client.getEmail(), design.getTitle(),
                        "Deposit received: PHP 500.00");
    }

    @Test
    void repeatedConfirmDoesNotSendDuplicateEmails() throws Exception {
        payAndConfirm().andExpect(status().isOk());
        verify(mailSender, timeout(WAIT_MS).times(2)).send(any(SimpleMailMessage.class));

        confirm().andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
        confirm().andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));

        // Give any (wrongly) queued async send time to run, then check the count is unchanged.
        verify(mailSender, after(1_500).times(2)).send(any(SimpleMailMessage.class));
    }

    @Test
    void failingMailServerDoesNotStopConfirmation() throws Exception {
        doThrow(new MailSendException("535 Authentication failed / connection timed out"))
                .when(mailSender).send(any(SimpleMailMessage.class));

        payAndConfirm()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        // Both emails were attempted (the first failure did not stop the second)...
        verify(mailSender, timeout(WAIT_MS).times(2)).send(any(SimpleMailMessage.class));

        // ...and the booking stayed confirmed: nothing was rolled back.
        Booking saved = bookings.findById(booking.getId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(saved.getPaidAt()).isNotNull();
        assertThat(designs.findById(design.getId()).orElseThrow().isAvailable()).isFalse();
    }
}
