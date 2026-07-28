package com.artgallery.repository;

import com.artgallery.model.Auction;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.Optional;

import java.util.List;

public interface AuctionRepository extends JpaRepository<Auction, Long> {
    List<Auction> findByStatus(String status);

    // Pessimistic write lock — forces concurrent bid transactions on the
    // SAME auction to serialize (block-and-wait) instead of racing on a
    // read-then-write of current_bid. Must be called inside a @Transactional
    // method (BidService.placeBidInternal already is) — the lock is held for the
    // duration of that transaction and released on commit/rollback.
    // NOTE: JPQL @Lock does not work with nativeQuery — this must stay JPQL.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Auction a WHERE a.id = :id")
    Optional<Auction> findByIdForUpdate(@Param("id") Long id);

    // FIX (timezone bug): all NOW()-based comparisons below have been replaced with
    // an explicit :cutoff parameter. The DB server's own NOW() reflects whatever
    // timezone the DB host's SYSTEM setting resolves to (confirmed UTC-ish on this
    // Aiven instance), while every timestamp actually WRITTEN into start_time/end_time
    // was computed in the app using Asia/Kolkata wall-clock time via LocalDateTime.now()
    // with no timezone normalization. Comparing IST-intended digits against a UTC NOW()
    // silently misclassifies auctions as "not yet ended" for ~5.5 hours after they've
    // actually ended by the app's own definition of "now". Passing :cutoff forces every
    // query to use the SAME clock (Java's LocalDateTime.now(APP_ZONE), IST) that already
    // decides "ended" everywhere else in the app (AuctionService.resolveStatus()).
    // Every caller MUST now pass LocalDateTime.now(ZoneId.of("Asia/Kolkata")) — do not
    // pass LocalDateTime.now() (system default zone) instead, or this fix is defeated
    // the moment the app runs on a host whose JVM default zone isn't IST.

    @Query(value = """
            SELECT a.*
            FROM auctions a
            WHERE :cutoff BETWEEN a.start_time AND a.end_time
            """, nativeQuery = true)
    List<Auction> findLiveAuctions(@Param("cutoff") LocalDateTime cutoff);

    @Query(value = """
            SELECT a.*
            FROM auctions a
            WHERE a.start_time > :cutoff
            """, nativeQuery = true)
    List<Auction> findUpcomingAuctions(@Param("cutoff") LocalDateTime cutoff);

    @Query(value = """
            SELECT a.*
            FROM auctions a
            WHERE a.end_time < :cutoff
            """, nativeQuery = true)
    List<Auction> findEndedAuctions(@Param("cutoff") LocalDateTime cutoff);

    @Query(value = """
            SELECT a.*
            FROM auctions a
            JOIN artworks aw ON a.artwork_id = aw.id
            WHERE :cutoff BETWEEN a.start_time AND a.end_time
              AND aw.category = :category
            """, nativeQuery = true)
    List<Auction> findLiveAuctionsByCategory(@Param("category") String category,
                                             @Param("cutoff") LocalDateTime cutoff);

    @Query(value = """
            SELECT a.*
            FROM auctions a
            JOIN artworks aw ON a.artwork_id = aw.id
            WHERE a.start_time > :cutoff
              AND aw.category = :category
            """, nativeQuery = true)
    List<Auction> findUpcomingAuctionsByCategory(@Param("category") String category,
                                                 @Param("cutoff") LocalDateTime cutoff);

    @Query(value = """
            SELECT a.*
            FROM auctions a
            JOIN artworks aw ON a.artwork_id = aw.id
            WHERE a.end_time < :cutoff
              AND aw.category = :category
            """, nativeQuery = true)
    List<Auction> findEndedAuctionsByCategory(@Param("category") String category,
                                              @Param("cutoff") LocalDateTime cutoff);

    @Query(value = """
            SELECT a.*
            FROM auctions a
            JOIN artworks aw ON a.artwork_id = aw.id
            WHERE aw.category = :category
            """, nativeQuery = true)
    List<Auction> findByCategory(@Param("category") String category);

    @Query(value = """
        SELECT aw.category, COALESCE(SUM(a.current_bid), 0) AS total_volume
        FROM auctions a
        JOIN artworks aw ON a.artwork_id = aw.id
        WHERE :cutoff BETWEEN a.start_time AND a.end_time
        GROUP BY aw.category
        ORDER BY total_volume DESC
        """, nativeQuery = true)
    List<Object[]> getLiveAuctionVolumeByCategory(@Param("cutoff") LocalDateTime cutoff);

    long countByWinnerId(@Param("winnerId") Long winnerId);

    @Query(value = """
        SELECT a.*
        FROM auctions a
        WHERE a.winner_id = :winnerId
          AND a.end_time < :cutoff
        ORDER BY a.end_time DESC
        LIMIT :limit
        """, nativeQuery = true)
    List<Auction> findRecentWins(@Param("winnerId") Long winnerId,
                                 @Param("limit") int limit,
                                 @Param("cutoff") LocalDateTime cutoff);

    @Query(value = """
        SELECT a.*
        FROM auctions a
        WHERE a.end_time >= :cutoff
        ORDER BY a.created_at DESC
        LIMIT :limit
        """, nativeQuery = true)
    List<Auction> findActiveAuctionsLimited(@Param("limit") int limit,
                                            @Param("cutoff") LocalDateTime cutoff);

    @Query(value = """
        SELECT COUNT(*)
        FROM auctions a
        WHERE a.end_time >= :cutoff
        """, nativeQuery = true)
    long countActiveAuctions(@Param("cutoff") LocalDateTime cutoff);


    @Query(value = """
        SELECT a.*
        FROM auctions a
        WHERE a.seller_id = :sellerId
        ORDER BY a.created_at DESC
        """, nativeQuery = true)
    List<Auction> findBySellerIdOrderByCreatedAtDesc(@Param("sellerId") Long sellerId);
    @Query(value = """
    SELECT a.*
    FROM auctions a
    WHERE a.seller_id = :sellerId
    ORDER BY a.id DESC
    """, nativeQuery = true)
    List<Auction> findBySellerIdOrderByIdDesc(@Param("sellerId") Long sellerId);
    @Query(value = """
        SELECT COUNT(*)
        FROM auctions a
        WHERE a.seller_id = :sellerId
        """, nativeQuery = true)
    long countBySellerId(@Param("sellerId") Long sellerId);

    @Query(value = """
        SELECT a.*
        FROM auctions a
        WHERE a.seller_id = :sellerId
          AND a.end_time >= :cutoff
        ORDER BY a.created_at DESC
        LIMIT :limit
        """, nativeQuery = true)
    List<Auction> findActiveAuctionsBySellerLimited(@Param("sellerId") Long sellerId,
                                                    @Param("limit") int limit,
                                                    @Param("cutoff") LocalDateTime cutoff);
    @Query(value = """
    SELECT a.*
    FROM auctions a
    WHERE a.winner_id = :winnerId
      AND a.end_time < :cutoff
    ORDER BY a.end_time DESC
    """, nativeQuery = true)
    List<Auction> findAllWonAuctions(@Param("winnerId") Long winnerId,
                                     @Param("cutoff") LocalDateTime cutoff);

    @Query(value = """
    SELECT a.*
    FROM auctions a
    WHERE a.id = :auctionId
      AND a.winner_id = :winnerId
    LIMIT 1
    """, nativeQuery = true)
    Optional<Auction> findWonAuctionByIdAndWinnerId(@Param("auctionId") Long auctionId,
                                                    @Param("winnerId") Long winnerId);

    // finds auctions that have ended but were never finalized (no winner assigned yet)
    // THIS is the query directly responsible for the bug you reported — auction 3
    // was invisible to this query because end_time (IST-intended) was still "in the
    // future" relative to DB NOW() (UTC-ish), even though it had genuinely ended by
    // the app's own IST clock.
    @Query(value = """
            SELECT a.*
            FROM auctions a
            WHERE a.end_time < :cutoff
              AND a.winner_id IS NULL
            """, nativeQuery = true)
    List<Auction> findEndedUnfinalizedAuctions(@Param("cutoff") LocalDateTime cutoff);

}