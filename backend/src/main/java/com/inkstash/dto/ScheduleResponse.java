package com.inkstash.dto;

import java.util.List;

public record ScheduleResponse(List<WorkingDayDto> days, List<DayOffDto> daysOff, int slotMinutes) {}