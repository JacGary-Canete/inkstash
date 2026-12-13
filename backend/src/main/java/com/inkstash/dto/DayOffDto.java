package com.inkstash.dto;

import java.time.LocalDate;

public record DayOffDto(Long id, LocalDate date, String reason) {}