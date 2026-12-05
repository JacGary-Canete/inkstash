package com.inkstash.repository;

import com.inkstash.model.DayOff;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface DayOffRepository extends JpaRepository<DayOff, Long> {
    List<DayOff> findByArtistIdAndDateGreaterThanEqualOrderByDateAsc(Long artistId, LocalDate from);
    boolean existsByArtistIdAndDate(Long artistId, LocalDate date);
}