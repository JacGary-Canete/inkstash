package com.inkstash;

import com.inkstash.model.*;
import com.inkstash.repository.*;
import com.inkstash.security.JwtService;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Builds test rows straight through the repositories, so each test controls the
 * exact booking state (expired, confirmed, ...) without going through the
 * schedule and booking endpoints. Not a Spring bean: tests construct it.
 */
class PaymentTestData {

    private final UserRepository users;
    private final ArtistProfileRepository profiles;
    private final FlashDesignRepository designs;
    private final BookingRepository bookings;
    private final JwtService jwt;

    PaymentTestData(UserRepository users, ArtistProfileRepository profiles, FlashDesignRepository designs,
                    BookingRepository bookings, JwtService jwt) {
        this.users = users;
        this.profiles = profiles;
        this.designs = designs;
        this.bookings = bookings;
        this.jwt = jwt;
    }

    void clear() {
        bookings.deleteAll();
        designs.deleteAll();
        profiles.deleteAll();
        users.deleteAll();
    }

    User user(Role role) {
        User u = new User();
        u.setEmail(role.name().toLowerCase() + "-" + UUID.randomUUID() + "@test.local");
        u.setPasswordHash("not-used-in-these-tests");
        u.setFullName("Test " + role.name().toLowerCase());
        u.setRole(role);
        u = users.save(u);
        if (role == Role.ARTIST) {
            ArtistProfile p = new ArtistProfile();
            p.setUser(u);
            p.setStudioName("Test Studio");
            p.setDepositPercent(new BigDecimal("20.00"));
            profiles.save(p);
        }
        return u;
    }

    FlashDesign design(User artist) {
        FlashDesign d = new FlashDesign();
        d.setArtist(artist);
        d.setTitle("Moth <b>& dagger</b>");
        d.setPrice(new BigDecimal("2500.00"));
        d.setAvailable(true);
        return designs.save(d);
    }

    /** A booking for tomorrow 10:00-12:00 whose hold ends at lockExpiresAt. */
    Booking booking(User client, FlashDesign design, BookingStatus status, Instant lockExpiresAt) {
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0).withSecond(0).withNano(0);
        Booking b = new Booking();
        b.setClient(client);
        b.setArtist(design.getArtist());
        b.setDesign(design);
        b.setStartTime(start);
        b.setEndTime(start.plusHours(2));
        b.setPrice(design.getPrice());
        b.setDepositPercent(new BigDecimal("20.00"));
        b.setDepositAmount(new BigDecimal("500.00"));
        b.setStatus(status);
        b.setLockExpiresAt(lockExpiresAt);
        return bookings.save(b);
    }

    Booking pendingBooking(User client, FlashDesign design) {
        return booking(client, design, BookingStatus.PENDING_PAYMENT, Instant.now().plusSeconds(600));
    }

    String token(User user) {
        return jwt.generateToken(user);
    }
}
