package com.artgallery.repository;

import com.artgallery.model.WalletTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Long> {

    List<WalletTransaction> findTop10ByWalletIdOrderByCreatedAtDesc(Long walletId);

    List<WalletTransaction> findByWalletIdAndType(Long walletId, String type);

    // FIX 2.3: real aggregate query, not a top-10 sum. Sums the SPECIFIC type
    // across ALL rows for this wallet, filtered to COMPLETED status only
    // (PENDING/FAILED transactions must never count toward lifetime totals).
    // COALESCE handles the zero-transactions case — without it, SUM() over
    // an empty result set returns SQL NULL, which Spring Data would try to
    // unbox into BigDecimal and throw a NullPointerException.
    @Query("SELECT COALESCE(SUM(t.amount), 0) FROM WalletTransaction t " +
            "WHERE t.walletId = :walletId AND t.type = :type AND t.status = 'COMPLETED'")
    BigDecimal sumByWalletIdAndTypeAndCompleted(@Param("walletId") Long walletId,
                                                @Param("type") String type);
}