package com.inkstash.dto;

import jakarta.validation.constraints.NotNull;
import java.time.DayOfWeek;
import java.time.LocalTime;

public record WorkingDayDto(
        @NotNull(message = "Day of week is required") DayOfWeek dayOfWeek,
        boolean working,
        LocalTime startTime,
        LocalTime endTime,
        LocalTime breakStart,
        LocalTime breakEnd
) {}