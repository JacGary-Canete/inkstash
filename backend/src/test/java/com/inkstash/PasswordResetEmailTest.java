package com.inkstash;

import com.inkstash.model.PasswordResetToken;
import com.inkstash.model.Role;
import com.inkstash.model.User;
import com.inkstash.repository.*;
import com.inkstash.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Forgot-password flow: the link goes out by email only, and the response never
 * reveals whether the account exists. Mail is on (dummy username) with a mocked
 * JavaMailSender; emails are sent asynchronously, so checks wait with timeout()/after().
 */
@SpringBootTest(properties = {
        "spring.mail.username=sender@inkstash.test",
        "app.mail.from=noreply@inkstash.test",
        "spring.datasource.url=jdbc:h2:mem:inkstash_password_reset;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class PasswordResetEmailTest {

    private static final String GENERIC =
            "If an account exists for that email, a password reset link has been sent.";
    private static final long WAIT_MS = 5_000;

    @MockitoBean JavaMailSender mailSender;

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired ArtistProfileRepository profiles;
    @Autowired FlashDesignRepository designs;
    @Autowired BookingRepository bookings;
    @Autowired PasswordResetTokenRepository resetTokens;
    @Autowired JwtService jwt;

    User user;

    @BeforeEach
    void setUp() {
        resetTokens.deleteAll(); // tokens reference users, so they go first
        PaymentTestData data = new PaymentTestData(users, profiles, designs, bookings, jwt);
        data.clear();
        user = data.user(Role.CLIENT);
    }

    private MvcResult forgot(String email) throws Exception {
        return mvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", aMapWithSize(1)))
                .andExpect(jsonPath("$.message").value(GENERIC))
                .andExpect(jsonPath("$.resetToken").doesNotExist())
                .andExpect(jsonPath("$.resetUrl").doesNotExist())
                .andReturn();
    }

    private String onlyToken() {
        List<PasswordResetToken> all = resetTokens.findAll();
        assertThat(all).hasSize(1);
        return all.get(0).getToken();
    }

    @Test
    void existingUserGetsEmailAndResponseHasNoTokenOrUrl() throws Exception {
        String body = forgot(user.getEmail()).getResponse().getContentAsString();

        String token = onlyToken();
        assertThat(body).doesNotContain(token).doesNotContain("reset-password");

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(WAIT_MS).times(1)).send(sent.capture());
        verify(mailSender, after(500).times(1)).send(any(SimpleMailMessage.class));

        SimpleMailMessage msg = sent.getValue();
        assertThat(msg.getTo()).containsExactly(user.getEmail());
        assertThat(msg.getFrom()).isEqualTo("noreply@inkstash.test");
        assertThat(msg.getText()).contains("http://localhost:5173/reset-password?token=" + token);
    }

    @Test
    void unknownEmailSendsNothingAndCreatesNoToken() throws Exception {
        forgot("nobody-here@test.local");

        verify(mailSender, after(1_500).never()).send(any(SimpleMailMessage.class));
        assertThat(resetTokens.count()).isZero();
    }

    @Test
    void responseIsIdenticalForKnownAndUnknownEmail() throws Exception {
        MvcResult known = forgot(user.getEmail());
        MvcResult unknown = forgot("nobody-here@test.local");

        assertThat(unknown.getResponse().getStatus()).isEqualTo(known.getResponse().getStatus());
        assertThat(unknown.getResponse().getContentType()).isEqualTo(known.getResponse().getContentType());
        assertThat(unknown.getResponse().getContentAsString()).isEqualTo(known.getResponse().getContentAsString());
    }

    @Test
    void linkFromTheEmailResetsThePassword() throws Exception {
        forgot(user.getEmail());

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(WAIT_MS)).send(sent.capture());
        String text = sent.getValue().getText();
        String token = text.substring(text.indexOf("token=") + 6).split("\\s")[0];

        mvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\",\"newPassword\":\"BrandNewPass123\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void failingMailServerStillReturnsTheGenericResponse() throws Exception {
        doThrow(new MailSendException("535 Authentication failed"))
                .when(mailSender).send(any(SimpleMailMessage.class));

        forgot(user.getEmail()); // asserts 200 + generic body

        verify(mailSender, timeout(WAIT_MS).times(1)).send(any(SimpleMailMessage.class));
        assertThat(resetTokens.count()).as("token is kept; the user can request again").isEqualTo(1);
    }
}
