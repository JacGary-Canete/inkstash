package com.inkstash.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record FlashDesignResponse(
        Long id, String title, String description, BigDecimal price, boolean available,
        Long artistId, String artistName, String studioName, BigDecimal depositPercent,
        Instant createdAt, Instant updatedAt
) {}