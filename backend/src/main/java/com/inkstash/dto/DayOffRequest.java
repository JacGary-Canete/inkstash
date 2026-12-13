package com.inkstash.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record DayOffRequest(
        @NotNull(message = "Date is required") LocalDate date,
        @Size(max = 120, message = "Reason must be at most 120 characters") String reason
) {}