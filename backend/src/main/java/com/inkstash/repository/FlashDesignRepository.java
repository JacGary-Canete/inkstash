package com.inkstash.repository;

import com.inkstash.model.FlashDesign;
import com.inkstash.model.FlashStyle;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface FlashDesignRepository extends JpaRepository<FlashDesign, Long> {
    List<FlashDesign> findByArtistIdOrderByCreatedAtDesc(Long artistId);
    List<FlashDesign> findByAvailableTrueOrderByCreatedAtDesc();
    List<FlashDesign> findByAvailableTrueAndStyleCategoryOrderByCreatedAtDesc(FlashStyle styleCategory);
    boolean existsByIdAndAvailableTrue(Long id);
}