package com.inkstash.service;

import com.inkstash.dto.BookingRequest;
import com.inkstash.dto.BookingResponse;
import com.inkstash.dto.SlotDto;
import com.inkstash.model.ArtistProfile;
import com.inkstash.model.Booking;
import com.inkstash.model.BookingStatus;
import com.inkstash.model.FlashDesign;
import com.inkstash.model.Role;
import com.inkstash.model.User;
import com.inkstash.repository.ArtistProfileRepository;
import com.inkstash.repository.BookingRepository;
import com.inkstash.repository.FlashDesignRepository;
import com.inkstash.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class BookingService {

    private final BookingRepository bookings;
    private final FlashDesignRepository designs;
    private final UserRepository users;
    private final ArtistProfileRepository profiles;
    private final ScheduleService schedule;
    private final int lockMinutes;

    public BookingService(BookingRepository bookings,
                          FlashDesignRepository designs,
                          UserRepository users,
                          ArtistProfileRepository profiles,
                          ScheduleService schedule,
                          @Value("${app.booking.lock-minutes}") int lockMinutes) {
        this.bookings = bookings;
        this.designs = designs;
        this.users = users;
        this.profiles = profiles;
        this.schedule = schedule;
        this.lockMinutes = lockMinutes;
    }

    /** Schedule slots minus anything currently held by another booking. */
    @Transactional(readOnly = true)
    public List<SlotDto> availableSlots(Long artistId, LocalDate date) {
        List<SlotDto> slots = schedule.slotsFor(artistId, date);
        if (slots.isEmpty()) return slots;

        List<Booking> blocking = bookings.findBlockingForArtistBetween(
                artistId, date.atStartOfDay(), date.plusDays(1).atStartOfDay(), Instant.now());

        return slots.stream()
                .filter(s -> blocking.stream().noneMatch(
                        b -> s.start().isBefore(b.getEndTime()) && b.getStartTime().isBefore(s.end())))
                .toList();
    }

    /**
     * READ_COMMITTED + a row lock on the artist makes concurrent bookings for the
     * same artist run one at a time, so the checks below cannot be raced.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingResponse create(User client, BookingRequest req) {
        requireRole(client, Role.CLIENT);

        FlashDesign design = designs.findById(req.designId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Flash design not found"));
        Long artistId = design.getArtist().getId();

        users.findByIdForUpdate(artistId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Artist not found"));

        if (!designs.existsByIdAndAvailableTrue(design.getId())) {
            throw conflict("This flash design is no longer available");
        }

        Instant now = Instant.now();
        if (bookings.countBlockingForDesign(design.getId(), now) > 0) {
            throw conflict("This design is currently reserved by another client");
        }

        LocalDateTime start = req.startTime();
        SlotDto slot = schedule.slotsFor(artistId, start.toLocalDate()).stream()
                .filter(s -> s.start().equals(start))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "That time is not an open slot for this artist"));

        if (bookings.countBlockingForArtist(artistId, slot.start(), slot.end(), now) > 0) {
            throw conflict("That time slot was just taken. Please pick another");
        }

        ArtistProfile profile = profiles.findByUserId(artistId).orElse(null);
        BigDecimal percent = profile == null ? null : profile.getDepositPercent();
        if (percent == null || percent.signum() <= 0) {
            throw conflict("This artist has not set a deposit percentage yet");
        }
        BigDecimal deposit = design.getPrice()
                .multiply(percent)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        if (deposit.signum() <= 0) {
            throw conflict("The deposit amount for this design is too small");
        }

        Booking booking = new Booking();
        booking.setClient(client);
        booking.setArtist(design.getArtist());
        booking.setDesign(design);
        booking.setStartTime(slot.start());
        booking.setEndTime(slot.end());
        booking.setPrice(design.getPrice());
        booking.setDepositPercent(percent);
        booking.setDepositAmount(deposit);
        booking.setStatus(BookingStatus.PENDING_PAYMENT);
        booking.setLockExpiresAt(now.plus(Duration.ofMinutes(lockMinutes)));

        return toResponse(bookings.save(booking));
    }

    @Transactional(readOnly = true)
    public List<BookingResponse> listForClient(User client) {
        requireRole(client, Role.CLIENT);
        return bookings.findByClientIdOrderByCreatedAtDesc(client.getId())
                .stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<BookingResponse> listForArtist(User artist) {
        requireRole(artist, Role.ARTIST);
        return bookings.findByArtistIdOrderByStartTimeDesc(artist.getId())
                .stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public BookingResponse getForClient(User client, Long id) {
        return toResponse(requireClientBooking(client, id));
    }

    @Transactional
    public BookingResponse cancelByClient(User client, Long id) {
        Booking b = requireClientBooking(client, id);
        if (isLapsed(b)) {
            b.setStatus(BookingStatus.EXPIRED);
            return toResponse(bookings.save(b));
        }
        if (b.getStatus() != BookingStatus.PENDING_PAYMENT) {
            throw conflict("Only unpaid bookings can be cancelled. The deposit is non-refundable");
        }
        b.setStatus(BookingStatus.CANCELLED);
        return toResponse(bookings.save(b));
    }

    @Transactional
    public BookingResponse completeByArtist(User artist, Long id) {
        Booking b = requireArtistBooking(artist, id);
        if (b.getStatus() != BookingStatus.CONFIRMED) {
            throw conflict("Only confirmed bookings can be marked as completed");
        }
        b.setStatus(BookingStatus.COMPLETED);
        return toResponse(bookings.save(b));
    }

    @Transactional
    public BookingResponse cancelByArtist(User artist, Long id) {
        Booking b = requireArtistBooking(artist, id);
        if (b.getStatus() != BookingStatus.CONFIRMED) {
            throw conflict("Only confirmed bookings can be cancelled by the artist");
        }
        b.setStatus(BookingStatus.CANCELLED);
        FlashDesign design = b.getDesign();
        design.setAvailable(true);
        designs.save(design);
        return toResponse(bookings.save(b));
    }

    // ----- helpers -----

    private Booking requireClientBooking(User client, Long id) {
        requireRole(client, Role.CLIENT);
        Booking b = bookings.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        if (!b.getClient().getId().equals(client.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only access your own bookings");
        }
        return b;
    }

    private Booking requireArtistBooking(User artist, Long id) {
        requireRole(artist, Role.ARTIST);
        Booking b = bookings.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        if (!b.getArtist().getId().equals(artist.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only manage bookings made with you");
        }
        return b;
    }

    private boolean isLapsed(Booking b) {
        return b.getStatus() == BookingStatus.PENDING_PAYMENT && !b.getLockExpiresAt().isAfter(Instant.now());
    }

    private void requireRole(User user, Role role) {
        if (user == null || user.getId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        if (user.getRole() != role) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This action requires the " + role + " role");
        }
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private BookingResponse toResponse(Booking b) {
        BookingStatus status = isLapsed(b) ? BookingStatus.EXPIRED : b.getStatus();
        ArtistProfile profile = profiles.findByUserId(b.getArtist().getId()).orElse(null);
        FlashDesign d = b.getDesign();
        String imageUrl = d.getImagePath() == null ? null : "/api/images/" + d.getImagePath();
        return new BookingResponse(
                b.getId(), status,
                d.getId(), d.getTitle(), imageUrl,
                b.getArtist().getId(), b.getArtist().getFullName(),
                profile != null ? profile.getStudioName() : null,
                b.getClient().getId(), b.getClient().getFullName(), b.getClient().getEmail(),
                b.getStartTime(), b.getEndTime(),
                b.getPrice(), b.getDepositPercent(), b.getDepositAmount(),
                b.getLockExpiresAt(), b.getPaidAt(), b.getCreatedAt());
    }
}