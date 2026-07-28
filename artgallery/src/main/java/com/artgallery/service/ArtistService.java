package com.artgallery.service;

import com.artgallery.model.Artist;
import com.artgallery.repository.ArtistRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ArtistService {

    private final ArtistRepository artistRepository;

    public ArtistService(ArtistRepository artistRepository) {
        this.artistRepository = artistRepository;
    }

    public List<Artist> getAllArtists() {
        return artistRepository.findAll();
    }

    public List<Artist> searchArtists(String name, String category) {
        if ((name == null || name.isBlank()) && (category == null || category.isBlank())) {
            return artistRepository.findAll();
        }
        return artistRepository.search(
                name == null ? "" : name.trim(),
                category == null ? "" : category.trim()
        );
    }
    // FIX 5.3: one-time backfill, called manually via a temporary admin
    // endpoint (below), NOT on every app startup. Matches each artwork's
    // artist_name string against an existing Artist.name; if no match,
    // creates a new Artist row using the agreed sentinel values for
    // required-but-unknown fields (birthYear=0, nationality="Unknown") so
    // the NOT NULL constraint on birth_year doesn't reject the insert.
    // Sentinel birth_year=0 is deliberately impossible as a real value —
    // makes auto-created "placeholder" artists trivially findable later via
    // `SELECT * FROM artists WHERE birth_year = 0` for manual cleanup.
    @org.springframework.transaction.annotation.Transactional
    public java.util.Map<String, Integer> backfillArtistIds(
            com.artgallery.repository.ArtworkRepository artworkRepository) {

        java.util.List<com.artgallery.model.Artwork> allArtworks = artworkRepository.findAll();
        int matched = 0;
        int created = 0;
        int skipped = 0;

        for (com.artgallery.model.Artwork artwork : allArtworks) {
            if (artwork.getArtist() != null) {
                skipped++;
                continue; // already has artist_id from a prior partial run
            }

            String name = artwork.getArtistName();
            if (name == null || name.isBlank()) {
                skipped++;
                continue; // nothing to match against, leave artist_id null
            }

            String trimmedName = name.trim();

            Artist match = artistRepository
                    .search(trimmedName, "")
                    .stream()
                    .filter(a -> a.getName() != null && a.getName().equalsIgnoreCase(trimmedName))
                    .findFirst()
                    .orElse(null);

            if (match != null) {
                artwork.setArtist(match);
                matched++;
            } else {
                Artist newArtist = new Artist();
                newArtist.setName(trimmedName);
                newArtist.setBirthYear((short) 0);       // sentinel: unknown
                newArtist.setNationality("Unknown");       // sentinel: unknown
                Artist saved = artistRepository.save(newArtist);
                artwork.setArtist(saved);
                created++;
            }

            artworkRepository.save(artwork);
        }

        java.util.Map<String, Integer> result = new java.util.HashMap<>();
        result.put("matched", matched);
        result.put("created", created);
        result.put("skipped", skipped);
        result.put("total", allArtworks.size());
        return result;
    }
    public List<Artist> searchArtists(String query) {
        return searchArtists(query, null);
    }
}