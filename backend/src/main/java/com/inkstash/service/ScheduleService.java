package com.inkstash.service;

import com.inkstash.dto.*;
import com.inkstash.model.DayOff;
import com.inkstash.model.Role;
import com.inkstash.model.User;
import com.inkstash.model.WorkingDay;
import com.inkstash.repository.DayOffRepository;
import com.inkstash.repository.UserRepository;
import com.inkstash.repository.WorkingDayRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ScheduleService {

    private final WorkingDayRepository workingDays;
    private final DayOffRepository daysOff;
    private final UserRepository users;
    private final int slotMinutes;
    private final ZoneId zone;

    public ScheduleService(WorkingDayRepository workingDays,
                           DayOffRepository daysOff,
                           UserRepository users,
                           @Value("${app.booking.slot-minutes}") int slotMinutes,
                           @Value("${app.timezone}") String timezone) {
        this.workingDays = workingDays;
        this.daysOff = daysOff;
        this.users = users;
        this.slotMinutes = slotMinutes;
        this.zone = ZoneId.of(timezone);
    }

    public ZoneId zone() { return zone; }
    public int slotMinutes() { return slotMinutes; }

    @Transactional(readOnly = true)
    public ScheduleResponse getSchedule(User artist) {
        requireArtist(artist);

        Map<DayOfWeek, WorkingDay> byDay = new EnumMap<>(DayOfWeek.class);
        workingDays.findByArtistId(artist.getId()).forEach(w -> byDay.put(w.getDayOfWeek(), w));

        List<WorkingDayDto> days = new ArrayList<>();
        for (DayOfWeek d : DayOfWeek.values()) {
            WorkingDay w = byDay.get(d);
            days.add(w == null
                    ? new WorkingDayDto(d, false, null, null, null, null)
                    : new WorkingDayDto(d, w.isWorking(), w.getStartTime(), w.getEndTime(),
                            w.getBreakStart(), w.getBreakEnd()));
        }

        List<DayOffDto> offs = daysOff
                .findByArtistIdAndDateGreaterThanEqualOrderByDateAsc(artist.getId(), LocalDate.now(zone))
                .stream().map(o -> new DayOffDto(o.getId(), o.getDate(), o.getReason())).toList();

        return new ScheduleResponse(days, offs, slotMinutes);
    }

    @Transactional
    public ScheduleResponse saveSchedule(User artist, ScheduleRequest req) {
        requireArtist(artist);

        Set<DayOfWeek> seen = EnumSet.noneOf(DayOfWeek.class);
        for (WorkingDayDto d : req.days()) {
            if (!seen.add(d.dayOfWeek())) {
                throw bad("Duplicate day in schedule: " + d.dayOfWeek());
            }
            validateDay(d);
        }

        Map<DayOfWeek, WorkingDay> existing = new EnumMap<>(DayOfWeek.class);
        workingDays.findByArtistId(artist.getId()).forEach(w -> existing.put(w.getDayOfWeek(), w));

        for (WorkingDayDto d : req.days()) {
            WorkingDay w = existing.getOrDefault(d.dayOfWeek(), new WorkingDay());
            w.setArtist(artist);
            w.setDayOfWeek(d.dayOfWeek());
            w.setWorking(d.working());
            if (d.working()) {
                w.setStartTime(d.startTime());
                w.setEndTime(d.endTime());
                w.setBreakStart(d.breakStart());
                w.setBreakEnd(d.breakEnd());
            } else {
                w.setStartTime(null);
                w.setEndTime(null);
                w.setBreakStart(null);
                w.setBreakEnd(null);
            }
            workingDays.save(w);
        }

        return getSchedule(artist);
    }

    @Transactional
    public DayOffDto addDayOff(User artist, DayOffRequest req) {
        requireArtist(artist);
        if (req.date().isBefore(LocalDate.now(zone))) {
            throw bad("Day off cannot be in the past");
        }
        if (daysOff.existsByArtistIdAndDate(artist.getId(), req.date())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That date is already marked as a day off");
        }
        DayOff off = new DayOff();
        off.setArtist(artist);
        off.setDate(req.date());
        String reason = req.reason() == null ? null : req.reason().trim();
        off.setReason(reason == null || reason.isEmpty() ? null : reason);
        DayOff saved = daysOff.save(off);
        return new DayOffDto(saved.getId(), saved.getDate(), saved.getReason());
    }

    @Transactional
    public void removeDayOff(User artist, Long id) {
        requireArtist(artist);
        DayOff off = daysOff.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Day off not found"));
        if (!off.getArtist().getId().equals(artist.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only remove your own days off");
        }
        daysOff.delete(off);
    }

    /** Open slots for an artist on a date, based on the schedule only. */
    @Transactional(readOnly = true)
    public List<SlotDto> slotsFor(Long artistId, LocalDate date) {
        users.findById(artistId)
                .filter(u -> u.getRole() == Role.ARTIST)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Artist not found"));

        LocalDateTime now = LocalDateTime.now(zone);
        if (date.isBefore(now.toLocalDate())) return List.of();
        if (daysOff.existsByArtistIdAndDate(artistId, date)) return List.of();

        WorkingDay wd = workingDays.findByArtistIdAndDayOfWeek(artistId, date.getDayOfWeek()).orElse(null);
        if (wd == null || !wd.isWorking()) return List.of();

        LocalDateTime end = date.atTime(wd.getEndTime());
        LocalDateTime breakStart = wd.getBreakStart() == null ? null : date.atTime(wd.getBreakStart());
        LocalDateTime breakEnd = wd.getBreakEnd() == null ? null : date.atTime(wd.getBreakEnd());

        List<SlotDto> slots = new ArrayList<>();
        LocalDateTime cur = date.atTime(wd.getStartTime());
        while (!cur.plusMinutes(slotMinutes).isAfter(end)) {
            LocalDateTime slotEnd = cur.plusMinutes(slotMinutes);
            boolean overlapsBreak = breakStart != null && cur.isBefore(breakEnd) && breakStart.isBefore(slotEnd);
            if (overlapsBreak) {
                cur = breakEnd;
                continue;
            }
            if (!cur.isBefore(now)) {
                slots.add(new SlotDto(cur, slotEnd));
            }
            cur = slotEnd;
        }
        return slots;
    }

    private void validateDay(WorkingDayDto d) {
        if (!d.working()) return;
        String day = d.dayOfWeek().toString();
        if (d.startTime() == null || d.endTime() == null) {
            throw bad(day + ": start and end time are required for a working day");
        }
        if (!d.startTime().isBefore(d.endTime())) {
            throw bad(day + ": start time must be before end time");
        }
        if (Duration.between(d.startTime(), d.endTime()).toMinutes() < slotMinutes) {
            throw bad(day + ": working hours must fit at least one " + slotMinutes + "-minute slot");
        }
        boolean hasBreak = d.breakStart() != null || d.breakEnd() != null;
        if (hasBreak) {
            if (d.breakStart() == null || d.breakEnd() == null) {
                throw bad(day + ": both break start and break end are required");
            }
            if (!d.breakStart().isBefore(d.breakEnd())) {
                throw bad(day + ": break start must be before break end");
            }
            if (d.breakStart().isBefore(d.startTime()) || d.breakEnd().isAfter(d.endTime())) {
                throw bad(day + ": break must be within working hours");
            }
        }
    }

    private void requireArtist(User user) {
        if (user == null || user.getId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        if (user.getRole() != Role.ARTIST) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This action requires the ARTIST role");
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}