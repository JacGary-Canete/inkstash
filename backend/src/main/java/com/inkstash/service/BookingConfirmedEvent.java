package com.inkstash.service;

/**
 * Published when a booking becomes CONFIRMED for the first time. Carries only the
 * id: listeners run after the transaction has committed and reload the booking.
 */
public record BookingConfirmedEvent(Long bookingId) {}
