package com.inkstash.service;

import com.inkstash.dto.FlashDesignRequest;
import com.inkstash.dto.FlashDesignResponse;
import com.inkstash.model.ArtistProfile;
import com.inkstash.model.FlashDesign;
import com.inkstash.model.Role;
import com.inkstash.model.User;
import com.inkstash.repository.ArtistProfileRepository;
import com.inkstash.repository.FlashDesignRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class FlashDesignService {

    private final FlashDesignRepository designRepository;
    private final ArtistProfileRepository artistProfileRepository;

    public FlashDesignService(FlashDesignRepository designRepository,
                              ArtistProfileRepository artistProfileRepository) {
        this.designRepository = designRepository;
        this.artistProfileRepository = artistProfileRepository;
    }

    @Transactional(readOnly = true)
    public List<FlashDesignResponse> listOwn(User artist) {
        requireRole(artist, Role.ARTIST);
        return designRepository.findByArtistIdOrderByCreatedAtDesc(artist.getId())
                .stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<FlashDesignResponse> browseAvailable(User client) {
        requireRole(client, Role.CLIENT);
        return designRepository.findByAvailableTrueOrderByCreatedAtDesc()
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    public FlashDesignResponse create(User artist, FlashDesignRequest req) {
        requireRole(artist, Role.ARTIST);
        FlashDesign design = new FlashDesign();
        design.setArtist(artist);
        apply(design, req);
        design.setAvailable(req.available() == null || req.available());
        return toResponse(designRepository.save(design));
    }

    @Transactional
    public FlashDesignResponse update(User artist, Long id, FlashDesignRequest req) {
        FlashDesign design = requireOwned(artist, id);
        apply(design, req);
        if (req.available() != null) design.setAvailable(req.available());
        return toResponse(designRepository.save(design));
    }

    @Transactional
    public FlashDesignResponse setAvailability(User artist, Long id, boolean available) {
        FlashDesign design = requireOwned(artist, id);
        design.setAvailable(available);
        return toResponse(designRepository.save(design));
    }

    @Transactional
    public void delete(User artist, Long id) {
        designRepository.delete(requireOwned(artist, id));
    }

    FlashDesign requireOwned(User artist, Long id) {
        requireRole(artist, Role.ARTIST);
        FlashDesign design = designRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Flash design not found"));
        if (!design.getArtist().getId().equals(artist.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only modify your own flash designs");
        }
        return design;
    }

    private void apply(FlashDesign design, FlashDesignRequest req) {
        design.setTitle(req.title().trim());
        String description = req.description() == null ? null : req.description().trim();
        design.setDescription(description == null || description.isEmpty() ? null : description);
        design.setPrice(req.price());
    }

    private void requireRole(User user, Role role) {
        if (user == null || user.getId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        if (user.getRole() != role) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This action requires the " + role + " role");
        }
    }

    private FlashDesignResponse toResponse(FlashDesign d) {
        ArtistProfile profile = artistProfileRepository.findByUserId(d.getArtist().getId()).orElse(null);
        return new FlashDesignResponse(
                d.getId(), d.getTitle(), d.getDescription(), d.getPrice(), d.isAvailable(),
                d.getArtist().getId(), d.getArtist().getFullName(),
                profile != null ? profile.getStudioName() : null,
                profile != null ? profile.getDepositPercent() : null,
                d.getCreatedAt(), d.getUpdatedAt());
    }
}