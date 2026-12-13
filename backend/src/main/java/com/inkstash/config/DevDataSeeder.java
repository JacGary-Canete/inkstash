package com.inkstash.config;

import com.inkstash.model.*;
import com.inkstash.repository.ArtistProfileRepository;
import com.inkstash.repository.FlashDesignRepository;
import com.inkstash.repository.UserRepository;
import com.inkstash.repository.WorkingDayRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Development sample data. Exists only when app.seed.enabled=true (SEED_ENABLED),
 * runs once at startup, and is idempotent: anything already present (users by
 * email, designs by title) is left untouched, including passwords.
 * The passwords below are throwaway development credentials; never enable this in production.
 */
@Component
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true")
public class DevDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);

    static final String ARTIST_EMAIL = "artist-test@example.com";
    static final String CLIENT_EMAIL = "client-test@example.com";
    static final String CLIENT2_EMAIL = "client2-test@example.com";
    private static final String ARTIST_PASSWORD = "TestArtist123!";
    private static final String CLIENT_PASSWORD = "TestClient123!";

    private static final Set<DayOfWeek> WORK_DAYS = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.SATURDAY);

    private record DesignSeed(String title, String description, FlashStyle style, String price) {}

    private static final DesignSeed[] DESIGNS = {
            new DesignSeed("Crescent Moth", "Bold blackwork moth with a crescent moon.", FlashStyle.BLACKWORK, "3500.00"),
            new DesignSeed("Fine-line Sparrow", "Small single-needle sparrow, wrist or ankle.", FlashStyle.MINIMALIST, "1800.00"),
            new DesignSeed("Koi and Waves", "Japanese koi in waves, forearm size.", FlashStyle.JAPANESE, "6500.00"),
    };

    /** What one run created; all zeros means everything was already there. */
    public record SeedResult(int users, int profiles, int workingDays, int designs) {
        public boolean nothingCreated() { return users + profiles + workingDays + designs == 0; }
    }

    private final UserRepository users;
    private final ArtistProfileRepository profiles;
    private final WorkingDayRepository workingDays;
    private final FlashDesignRepository designs;
    private final PasswordEncoder passwordEncoder;

    public DevDataSeeder(UserRepository users, ArtistProfileRepository profiles,
                         WorkingDayRepository workingDays, FlashDesignRepository designs,
                         PasswordEncoder passwordEncoder) {
        this.users = users;
        this.profiles = profiles;
        this.workingDays = workingDays;
        this.designs = designs;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        log.warn("app.seed.enabled=true: seeding development data (do not use in production)");
        SeedResult r = seed();
        log.info("Dev seed done: created {} users, {} profiles, {} working days, {} designs",
                r.users(), r.profiles(), r.workingDays(), r.designs());
    }

    /**
     * Creates whatever is missing. Each save runs in its own transaction, so an
     * interrupted run leaves valid rows and the next run fills in the rest.
     */
    public SeedResult seed() {
        int[] created = new int[4];

        User artist = user(ARTIST_EMAIL, "Test Artist", Role.ARTIST, ARTIST_PASSWORD, created);
        user(CLIENT_EMAIL, "Test Client", Role.CLIENT, CLIENT_PASSWORD, created);
        user(CLIENT2_EMAIL, "Second Test Client", Role.CLIENT, CLIENT_PASSWORD, created);

        if (profiles.findByUserId(artist.getId()).isEmpty()) {
            ArtistProfile p = new ArtistProfile();
            p.setUser(artist);
            p.setStudioName("Ink Studio");
            p.setDepositPercent(new BigDecimal("20.00"));
            profiles.save(p);
            created[1]++;
        }

        for (DayOfWeek day : WORK_DAYS) {
            if (workingDays.findByArtistIdAndDayOfWeek(artist.getId(), day).isEmpty()) {
                WorkingDay w = new WorkingDay();
                w.setArtist(artist);
                w.setDayOfWeek(day);
                w.setWorking(true);
                w.setStartTime(LocalTime.of(9, 0));
                w.setEndTime(LocalTime.of(18, 0));
                w.setBreakStart(LocalTime.of(12, 0));
                w.setBreakEnd(LocalTime.of(13, 0));
                workingDays.save(w);
                created[2]++;
            }
        }

        Set<String> existingTitles = designs.findByArtistIdOrderByCreatedAtDesc(artist.getId()).stream()
                .map(FlashDesign::getTitle).collect(Collectors.toSet());
        for (DesignSeed s : DESIGNS) {
            if (!existingTitles.contains(s.title())) {
                FlashDesign d = new FlashDesign();
                d.setArtist(artist);
                d.setTitle(s.title());
                d.setDescription(s.description());
                d.setStyleCategory(s.style());
                d.setPrice(new BigDecimal(s.price()));
                d.setAvailable(true);
                designs.save(d);
                created[3]++;
            }
        }

        return new SeedResult(created[0], created[1], created[2], created[3]);
    }

    private User user(String email, String fullName, Role role, String rawPassword, int[] created) {
        return users.findByEmail(email).orElseGet(() -> {
            User u = new User();
            u.setEmail(email);
            u.setFullName(fullName);
            u.setRole(role);
            u.setPasswordHash(passwordEncoder.encode(rawPassword));
            created[0]++;
            return users.save(u);
        });
    }
}
