package com.artgallery.repository;

import com.artgallery.model.Wallet;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface WalletRepository extends JpaRepository<Wallet, Long> {
    Optional<Wallet> findByUserId(Integer userId);

    // FIX 2.1/2.2: Pessimistic write lock on the wallet row — same pattern as
    // AuctionRepository.findByIdForUpdate(). Forces concurrent mutations on the
    // SAME wallet (deposit, hold, release, payment) to serialize instead of racing
    // on a read-then-write of balance/heldBalance. Must be called inside a
    // @Transactional method — the lock is released on commit/rollback.
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT w FROM Wallet w WHERE w.userId = :userId")
    Optional<Wallet> findByUserIdForUpdate(@org.springframework.data.repository.query.Param("userId") Integer userId);
}