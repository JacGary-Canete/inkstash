package com.inkstash.dto;

import com.inkstash.model.BookingStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

public record BookingResponse(
        Long id,
        BookingStatus status,
        Long designId,
        String designTitle,
        String designImageUrl,
        Long artistId,
        String artistName,
        String studioName,
        Long clientId,
        String clientName,
        String clientEmail,
        LocalDateTime startTime,
        LocalDateTime endTime,
        BigDecimal price,
        BigDecimal depositPercent,
        BigDecimal depositAmount,
        Instant lockExpiresAt,
        Instant paidAt,
        Instant createdAt
) {}