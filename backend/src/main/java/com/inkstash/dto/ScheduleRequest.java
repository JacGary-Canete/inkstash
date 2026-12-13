package com.inkstash.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ScheduleRequest(
        @NotNull(message = "Days are required")
        @Size(min = 1, max = 7, message = "Provide between 1 and 7 days")
        List<@Valid WorkingDayDto> days
) {}