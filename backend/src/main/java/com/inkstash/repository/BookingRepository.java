package com.inkstash.repository;

import com.inkstash.model.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    List<Booking> findByClientIdOrderByCreatedAtDesc(Long clientId);

    Optional<Booking> findByCheckoutSessionId(String checkoutSessionId);

    List<Booking> findByArtistIdOrderByStartTimeDesc(Long artistId);

    boolean existsByDesignId(Long designId);

    /** Bookings holding the design: confirmed, or pending with an unexpired lock. */
    @Query("""
            select count(b) from Booking b
            where b.design.id = :designId
              and (b.status = com.inkstash.model.BookingStatus.CONFIRMED
                   or (b.status = com.inkstash.model.BookingStatus.PENDING_PAYMENT and b.lockExpiresAt > :now))
            """)
    long countBlockingForDesign(@Param("designId") Long designId, @Param("now") Instant now);

    /** Bookings holding the artist's time between slotStart and slotEnd. */
    @Query("""
            select count(b) from Booking b
            where b.artist.id = :artistId
              and b.startTime < :slotEnd and b.endTime > :slotStart
              and (b.status = com.inkstash.model.BookingStatus.CONFIRMED
                   or (b.status = com.inkstash.model.BookingStatus.PENDING_PAYMENT and b.lockExpiresAt > :now))
            """)
    long countBlockingForArtist(@Param("artistId") Long artistId,
                                @Param("slotStart") LocalDateTime slotStart,
                                @Param("slotEnd") LocalDateTime slotEnd,
                                @Param("now") Instant now);

    @Query("""
            select b from Booking b
            where b.artist.id = :artistId
              and b.startTime < :rangeTo and b.endTime > :rangeFrom
              and (b.status = com.inkstash.model.BookingStatus.CONFIRMED
                   or (b.status = com.inkstash.model.BookingStatus.PENDING_PAYMENT and b.lockExpiresAt > :now))
            """)
    List<Booking> findBlockingForArtistBetween(@Param("artistId") Long artistId,
                                               @Param("rangeFrom") LocalDateTime rangeFrom,
                                               @Param("rangeTo") LocalDateTime rangeTo,
                                               @Param("now") Instant now);

    @Modifying(clearAutomatically = true)
    @Query("""
            update Booking b set b.status = com.inkstash.model.BookingStatus.EXPIRED
            where b.status = com.inkstash.model.BookingStatus.PENDING_PAYMENT and b.lockExpiresAt <= :now
            """)
    int expireLapsed(@Param("now") Instant now);
}