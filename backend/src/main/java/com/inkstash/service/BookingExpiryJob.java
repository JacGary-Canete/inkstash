package com.inkstash.service;

import com.inkstash.repository.BookingRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Component
public class BookingExpiryJob {

    private final BookingRepository bookings;

    public BookingExpiryJob(BookingRepository bookings) {
        this.bookings = bookings;
    }

    /** Marks unpaid bookings whose 10-minute lock has lapsed as EXPIRED. */
    @Scheduled(fixedDelay = 60_000)
    @Transactional
    public void expireLapsedLocks() {
        bookings.expireLapsed(Instant.now());
    }
}