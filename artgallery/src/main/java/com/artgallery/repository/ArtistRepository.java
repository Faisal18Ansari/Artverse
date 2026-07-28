package com.artgallery.repository;

import com.artgallery.model.Artist;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ArtistRepository extends JpaRepository<Artist, Integer> {

    // FIX 6.1: was the ONLY caller, and it fed the same string into BOTH
    // slots, meaning "name" and "category" were never actually independent
    // filters — searching "Cubism" matched on category fine, but so would
    // searching an artist's actual name accidentally matching a category
    // substring, with no way to say "just filter by category, not name."
    // This mirrors ArtworkRepository.search()'s existing pattern (separate
    // :q / :category params) for consistency across the two similar features.
    @Query("""
            SELECT a FROM Artist a
            WHERE (:name IS NULL OR :name = '' OR LOWER(a.name) LIKE LOWER(CONCAT('%', :name, '%')))
              AND (:category IS NULL OR :category = '' OR LOWER(a.styleCategory) = LOWER(:category))
            """)
    List<Artist> search(@Param("name") String name, @Param("category") String category);
}