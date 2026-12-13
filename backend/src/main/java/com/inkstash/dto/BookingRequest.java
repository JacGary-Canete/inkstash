package com.inkstash.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record BookingRequest(
        @NotNull(message = "Design is required") Long designId,
        @NotNull(message = "Start time is required") LocalDateTime startTime
) {}