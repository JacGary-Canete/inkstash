package com.inkstash.dto;

import com.inkstash.model.FlashStyle;
import java.math.BigDecimal;
import java.time.Instant;

public record FlashDesignResponse(
        Long id, String title, String description, BigDecimal price,
        FlashStyle styleCategory, String imageUrl, boolean available,
        Long artistId, String artistName, String studioName, BigDecimal depositPercent,
        Instant createdAt, Instant updatedAt
) {}