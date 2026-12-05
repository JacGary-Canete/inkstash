package com.inkstash.repository;

import com.inkstash.model.WorkingDay;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Optional;

public interface WorkingDayRepository extends JpaRepository<WorkingDay, Long> {
    List<WorkingDay> findByArtistId(Long artistId);
    Optional<WorkingDay> findByArtistIdAndDayOfWeek(Long artistId, DayOfWeek dayOfWeek);
}