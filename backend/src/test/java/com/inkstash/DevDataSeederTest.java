package com.inkstash;

import com.inkstash.config.DevDataSeeder;
import com.inkstash.model.*;
import com.inkstash.repository.*;
import com.inkstash.service.ScheduleService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Seeder with the flag on. It already ran once at startup (ApplicationRunner);
 * these tests check that run and then call seed() again directly. Each test
 * leaves the data as the seeder would, so test order does not matter.
 */
@SpringBootTest(properties = {
        "app.seed.enabled=true",
        "spring.datasource.url=jdbc:h2:mem:inkstash_seed;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class DevDataSeederTest {

    @Autowired DevDataSeeder seeder;
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired ArtistProfileRepository profiles;
    @Autowired WorkingDayRepository workingDays;
    @Autowired FlashDesignRepository designs;
    @Autowired ScheduleService schedule;

    private User artist() {
        return users.findByEmail("artist-test@example.com").orElseThrow();
    }

    private void assertCanLogIn(String email, String password, String role) throws Exception {
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value(role));
    }

    @Test
    void startupRunCreatedEverythingOnce() throws Exception {
        assertThat(users.count()).isEqualTo(3);
        assertThat(users.findByEmail("client-test@example.com")).get()
                .extracting(User::getRole).isEqualTo(Role.CLIENT);
        assertThat(users.findByEmail("client2-test@example.com")).get()
                .extracting(User::getRole).isEqualTo(Role.CLIENT);

        // Passwords were hashed with the app's encoder: the real login endpoint accepts them.
        assertCanLogIn("artist-test@example.com", "TestArtist123!", "ARTIST");
        assertCanLogIn("client-test@example.com", "TestClient123!", "CLIENT");
        assertCanLogIn("client2-test@example.com", "TestClient123!", "CLIENT");
        assertThat(artist().getPasswordHash()).doesNotContain("TestArtist123!");

        ArtistProfile profile = profiles.findByUserId(artist().getId()).orElseThrow();
        assertThat(profile.getStudioName()).isEqualTo("Ink Studio");
        assertThat(profile.getDepositPercent()).isEqualByComparingTo(new BigDecimal("20"));

        List<WorkingDay> days = workingDays.findByArtistId(artist().getId());
        assertThat(days).extracting(WorkingDay::getDayOfWeek).containsExactlyInAnyOrder(
                DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY);
        assertThat(days).allSatisfy(d -> {
            assertThat(d.isWorking()).isTrue();
            assertThat(d.getStartTime()).isEqualTo(LocalTime.of(9, 0));
            assertThat(d.getEndTime()).isEqualTo(LocalTime.of(18, 0));
            assertThat(d.getBreakStart()).isEqualTo(LocalTime.of(12, 0));
            assertThat(d.getBreakEnd()).isEqualTo(LocalTime.of(13, 0));
        });

        List<FlashDesign> seeded = designs.findByArtistIdOrderByCreatedAtDesc(artist().getId());
        assertThat(seeded).hasSize(3).allMatch(FlashDesign::isAvailable);
        assertThat(seeded).extracting(FlashDesign::getStyleCategory).doesNotHaveDuplicates();
        assertThat(seeded).extracting(FlashDesign::getPrice).doesNotHaveDuplicates();
    }

    @Test
    void scheduleGivesBookableSlotsAroundTheBreak() {
        LocalDate nextMonday = LocalDate.now(schedule.zone()).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        LocalDate nextSunday = LocalDate.now(schedule.zone()).with(TemporalAdjusters.next(DayOfWeek.SUNDAY));

        // 120-minute slots: 9-11, (11-13 hits the break), 13-15, 15-17, (17-19 runs past 18:00)
        assertThat(schedule.slotsFor(artist().getId(), nextMonday))
                .extracting(s -> s.start().toLocalTime())
                .containsExactly(LocalTime.of(9, 0), LocalTime.of(13, 0), LocalTime.of(15, 0));
        assertThat(schedule.slotsFor(artist().getId(), nextSunday)).isEmpty();
    }

    @Test
    void secondRunCreatesNothing() {
        long usersBefore = users.count();
        long daysBefore = workingDays.count();
        long designsBefore = designs.count();

        DevDataSeeder.SeedResult again = seeder.seed();

        assertThat(again.nothingCreated()).as("second run result %s", again).isTrue();
        assertThat(users.count()).isEqualTo(usersBefore);
        assertThat(profiles.count()).isEqualTo(1);
        assertThat(workingDays.count()).isEqualTo(daysBefore);
        assertThat(designs.count()).isEqualTo(designsBefore);
    }

    @Test
    void existingDataIsNeverOverwrittenAndGapsAreFilled() {
        // A user who changed their password keeps it.
        User client2 = users.findByEmail("client2-test@example.com").orElseThrow();
        String originalHash = client2.getPasswordHash();
        client2.setPasswordHash("changed-by-user");
        users.save(client2);

        // A design that was edited keeps its edits; one that was deleted comes back.
        FlashDesign moth = designs.findByArtistIdOrderByCreatedAtDesc(artist().getId()).stream()
                .filter(d -> d.getTitle().equals("Crescent Moth")).findFirst().orElseThrow();
        moth.setPrice(new BigDecimal("9999.00"));
        designs.save(moth);
        FlashDesign sparrow = designs.findByArtistIdOrderByCreatedAtDesc(artist().getId()).stream()
                .filter(d -> d.getTitle().equals("Fine-line Sparrow")).findFirst().orElseThrow();
        designs.delete(sparrow);

        try {
            DevDataSeeder.SeedResult r = seeder.seed();

            assertThat(r).isEqualTo(new DevDataSeeder.SeedResult(0, 0, 0, 1));
            assertThat(users.findByEmail("client2-test@example.com").orElseThrow().getPasswordHash())
                    .isEqualTo("changed-by-user");
            assertThat(designs.findById(moth.getId()).orElseThrow().getPrice())
                    .isEqualByComparingTo("9999.00");
            assertThat(designs.findByArtistIdOrderByCreatedAtDesc(artist().getId()))
                    .extracting(FlashDesign::getTitle)
                    .containsExactlyInAnyOrder("Crescent Moth", "Fine-line Sparrow", "Koi and Waves");
        } finally {
            // Put things back so the other tests see the seeded state.
            User c = users.findByEmail("client2-test@example.com").orElseThrow();
            c.setPasswordHash(originalHash);
            users.save(c);
            FlashDesign m = designs.findById(moth.getId()).orElseThrow();
            m.setPrice(new BigDecimal("3500.00"));
            designs.save(m);
        }
    }
}
