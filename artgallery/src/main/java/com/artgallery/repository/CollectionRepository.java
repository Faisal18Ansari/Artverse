package com.artgallery.repository;

import com.artgallery.model.CollectionItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CollectionRepository extends JpaRepository<CollectionItem, Long> {

    boolean existsByAuctionId(Long auctionId);

    List<CollectionItem> findByUserIdOrderByIdDesc(Long userId);

    @Query("""
            SELECT c FROM CollectionItem c
            JOIN Artwork a ON c.artworkId = a.id
            WHERE c.userId = :userId
              AND (:category IS NULL OR :category = '' OR LOWER(a.category) = LOWER(:category))
              AND (:q IS NULL OR :q = ''
                   OR LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(a.artistName) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY c.id DESC
            """)
    List<CollectionItem> findFiltered(@Param("userId") Long userId,
                                      @Param("category") String category,
                                      @Param("q") String q);
}