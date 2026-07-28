package com.artgallery.service;

import com.artgallery.model.Wallet;
import com.artgallery.model.WalletTransaction;
import com.artgallery.repository.WalletRepository;
import com.artgallery.repository.WalletTransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import com.artgallery.exception.InsufficientFundsException;

@Service
public class WalletService {

    //  HARD LIMITS — single source of truth
    public static final BigDecimal MAX_DEPOSIT_PER_TXN  = new BigDecimal("50000");   // ₹50,000 per deposit
    public static final BigDecimal MAX_WALLET_BALANCE    = new BigDecimal("500000");  // ₹5,00,000 max balance
    public static final BigDecimal MIN_DEPOSIT           = new BigDecimal("100");     // ₹100 minimum

    // Bot gets a generous but sane cap
    private static final BigDecimal BOT_MAX_BALANCE      = new BigDecimal("2000000"); // ₹20,00,000

    private final WalletRepository walletRepository;
    private final WalletTransactionRepository txnRepository;

    public WalletService(WalletRepository walletRepository, WalletTransactionRepository txnRepository) {
        this.walletRepository = walletRepository;
        this.txnRepository = txnRepository;
    }

    public Wallet getOrCreateWallet(Integer userId) {
        return walletRepository.findByUserId(userId).orElseGet(() -> {
            Wallet w = new Wallet();
            w.setUserId(userId);
            w.setBalance(BigDecimal.ZERO);
            w.setCreatedAt(LocalDateTime.now());
            w.setUpdatedAt(LocalDateTime.now());
            return walletRepository.save(w);
        });
    }

    public List<WalletTransaction> getRecentTransactions(Long walletId) {
        return txnRepository.findTop10ByWalletIdOrderByCreatedAtDesc(walletId);
    }
    // FIX 2.3: was summing only the top-10-most-recent transactions and calling
    // it a "total" — mathematically wrong for anyone with 11+ transactions.
    // Now uses a real DB-side aggregate over every COMPLETED row of that type,
    // not a hardcoded window. Method signature/return type unchanged, so every
    // caller (UserAccountController, useraccount.html) needs zero changes.
    public BigDecimal getTotalAdded(Long walletId) {
        return txnRepository.sumByWalletIdAndTypeAndCompleted(walletId, "DEPOSIT");
    }

    public BigDecimal getTotalSpent(Long walletId) {
        return txnRepository.sumByWalletIdAndTypeAndCompleted(walletId, "SPEND");
    }
    @Transactional
    public void deposit(Integer userId, BigDecimal amount) {
        if (userId == null) throw new IllegalArgumentException("userId is required");
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
        amount = amount.setScale(2, RoundingMode.DOWN);

        //  Minimum deposit
        if (amount.compareTo(MIN_DEPOSIT) < 0) {
            throw new IllegalArgumentException("Minimum deposit is ₹" + MIN_DEPOSIT.toPlainString());
        }

        //  Per-transaction cap
        if (amount.compareTo(MAX_DEPOSIT_PER_TXN) > 0) {
            throw new IllegalArgumentException(
                    "Maximum deposit per transaction is ₹" + MAX_DEPOSIT_PER_TXN.toPlainString()
            );
        }
        Wallet wallet = walletRepository.findByUserIdForUpdate(userId)
                .orElseGet(() -> getOrCreateWallet(userId));

        // Balance cap — user cannot exceed MAX_WALLET_BALANCE
        BigDecimal newBalance = wallet.getBalance().add(amount);
        if (newBalance.compareTo(MAX_WALLET_BALANCE) > 0) {
            BigDecimal remaining = MAX_WALLET_BALANCE.subtract(wallet.getBalance());
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException(
                        "Wallet is at maximum capacity (₹" + MAX_WALLET_BALANCE.toPlainString() + "). " +
                                "Please spend some funds before topping up."
                );
            }
            throw new IllegalArgumentException(
                    "This deposit would exceed your wallet limit. You can add at most ₹" +
                            remaining.setScale(2, RoundingMode.DOWN).toPlainString() + " more."
            );
        }

        wallet.setBalance(wallet.getBalance().add(amount));
        wallet.setUpdatedAt(LocalDateTime.now());
        walletRepository.save(wallet);

        WalletTransaction txn = new WalletTransaction();
        txn.setWalletId(wallet.getId());
        txn.setType("DEPOSIT");
        txn.setAmount(amount);
        txn.setStatus("COMPLETED");
        txn.setDescription("Wallet top-up");
        txn.setCreatedAt(LocalDateTime.now());
        txnRepository.save(txn);
    }
    @Transactional
    public void depositForBot(Integer userId, BigDecimal amount) {
        if (userId == null) return;

        Wallet wallet = walletRepository.findByUserIdForUpdate(userId)
                .orElseGet(() -> getOrCreateWallet(userId));

        // Bot wallet cap — ₹20,00,000, no infinite money glitch
        if (wallet.getBalance().compareTo(BOT_MAX_BALANCE) >= 0) {
            return; // Already funded enough, skip silently
        }

        BigDecimal topUp = BOT_MAX_BALANCE.subtract(wallet.getBalance());
        wallet.setBalance(BOT_MAX_BALANCE.setScale(2, RoundingMode.DOWN));
        wallet.setUpdatedAt(LocalDateTime.now());
        walletRepository.save(wallet);

        // Log the bot top-up as a system transaction for audit trail
        WalletTransaction txn = new WalletTransaction();
        txn.setWalletId(wallet.getId());
        txn.setType("DEPOSIT");
        txn.setAmount(topUp.setScale(2, RoundingMode.DOWN));
        txn.setStatus("COMPLETED");
        txn.setDescription("System: Bot wallet top-up");
        txn.setCreatedAt(LocalDateTime.now());
        txnRepository.save(txn);
    }

    @Transactional
    public void holdAmount(Integer userId, BigDecimal amount) {
        // FIX 2.1/2.2: locked fetch + @Transactional. Without this, two concurrent
        // holdAmount() calls on the same wallet (e.g. a human bidding while a bot
        // war is also touching wallets, or two browser tabs) can both read the
        // same availableBalance, both pass the check below, and both commit —
        // letting heldBalance exceed the user's real balance. The lock forces the
        // second call to wait until the first one's write is durable.
        Wallet wallet = walletRepository.findByUserIdForUpdate(userId)
                .orElseGet(() -> getOrCreateWallet(userId));

        if (wallet.getAvailableBalance().compareTo(amount) < 0) {
            throw new InsufficientFundsException("Insufficient available balance");
        }

        wallet.setHeldBalance(wallet.getHeldBalance().add(amount));
        wallet.setUpdatedAt(LocalDateTime.now());
        walletRepository.save(wallet);

        // FIX 2.4: was silent. Every other wallet mutation (deposit, payment,
        // bot payout) logs a WalletTransaction — hold/release were the two
        // gaps, despite being the MOST frequently called wallet operations in
        // the app (fires on every single bid). Type "HOLD" is new; doesn't
        // collide with existing types (DEPOSIT/SPEND) used elsewhere, so
        // getTotalAdded()/getTotalSpent() (fixed in 2.3) are unaffected — those
        // filter on DEPOSIT/SPEND specifically and will correctly ignore HOLD/
        // RELEASE rows, which is what we want since held funds haven't been
        // SPENT yet, only earmarked.
        logWalletTransaction(wallet.getId(), "HOLD", amount, "Funds held for active bid");
    }

    @Transactional
    public void releaseAmount(Integer userId, BigDecimal amount) {
        Wallet wallet = walletRepository.findByUserIdForUpdate(userId)
                .orElseGet(() -> getOrCreateWallet(userId));

        BigDecimal newHeld = wallet.getHeldBalance().subtract(amount);
        if (newHeld.compareTo(BigDecimal.ZERO) < 0) {
            newHeld = BigDecimal.ZERO;
        }

        wallet.setHeldBalance(newHeld);
        wallet.setUpdatedAt(LocalDateTime.now());
        walletRepository.save(wallet);

        logWalletTransaction(wallet.getId(), "RELEASE", amount, "Held funds released");
    }

    private void logWalletTransaction(Long walletId, String type, BigDecimal amount, String description) {
        WalletTransaction txn = new WalletTransaction();
        txn.setWalletId(walletId);
        txn.setType(type);
        txn.setAmount(amount);
        txn.setStatus("COMPLETED");
        txn.setDescription(description);
        txn.setCreatedAt(LocalDateTime.now());
        txnRepository.save(txn);
    }
    /**
     * FIX 6: moves winnings directly from a bot's wallet to the human seller's wallet.
     * Bots have effectively unlimited funded balances (see depositForBot), so this is a
     * straightforward debit/credit, not a hold/release — bots never had this amount "held"
     * in the same tracked sense human bidders do.
     */
    @Transactional
    public void transferBotWinningsToSeller(Integer botUserId, Integer sellerUserId, BigDecimal amount) {
        if (botUserId == null || sellerUserId == null) {
            throw new IllegalArgumentException("botUserId and sellerUserId are required");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }

        Wallet botWallet = walletRepository.findByUserIdForUpdate(botUserId)
                .orElseGet(() -> getOrCreateWallet(botUserId));
        Wallet sellerWallet = walletRepository.findByUserIdForUpdate(sellerUserId)
                .orElseGet(() -> getOrCreateWallet(sellerUserId));

        if (botWallet.getBalance().compareTo(amount) < 0) {
            // Bot wallets are auto-topped-up (see ensureBotWallet in BotService),
            // so this should be rare, but never silently overdraw.
            throw new IllegalStateException("Bot wallet has insufficient balance for payout");
        }

        botWallet.setBalance(botWallet.getBalance().subtract(amount));
        botWallet.setUpdatedAt(LocalDateTime.now());
        walletRepository.save(botWallet);

        sellerWallet.setBalance(sellerWallet.getBalance().add(amount));
        sellerWallet.setUpdatedAt(LocalDateTime.now());
        walletRepository.save(sellerWallet);

        WalletTransaction debit = new WalletTransaction();
        debit.setWalletId(botWallet.getId());
        debit.setType("SPEND");
        debit.setAmount(amount);
        debit.setStatus("COMPLETED");
        debit.setDescription("Auction win payout to seller");
        debit.setCreatedAt(LocalDateTime.now());
        txnRepository.save(debit);

        WalletTransaction credit = new WalletTransaction();
        credit.setWalletId(sellerWallet.getId());
        credit.setType("DEPOSIT");
        credit.setAmount(amount);
        credit.setStatus("COMPLETED");
        credit.setDescription("Auction sale payout (bot buyer)");
        credit.setCreatedAt(LocalDateTime.now());
        txnRepository.save(credit);
    }
    /**
     * called when a won auction's payment is confirmed.
     * Releases the winner's held bid amount (it was locked during bidding,
     * now it's being spent for real) and deducts the actual payable total
     * (bid + shipping + tax) from the wallet's real balance.
     */
    @Transactional
    public void completeAuctionPayment(Integer userId, BigDecimal heldBidAmount, BigDecimal totalPayable) {
        if (userId == null) {
            throw new IllegalArgumentException("userId is required");
        }
        if (totalPayable == null || totalPayable.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("totalPayable must be positive");
        }

        Wallet wallet = walletRepository.findByUserIdForUpdate(userId)
                .orElseGet(() -> getOrCreateWallet(userId));

        // Release the hold that was locking these funds during the bidding phase.
        if (heldBidAmount != null && heldBidAmount.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal newHeld = wallet.getHeldBalance().subtract(heldBidAmount);
            wallet.setHeldBalance(newHeld.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : newHeld);
        }

        // Deduct the real payable total (bid + shipping + tax) from actual balance.
        if (wallet.getBalance().compareTo(totalPayable) < 0) {
            throw new IllegalStateException("Insufficient balance to complete payment");
        }
        wallet.setBalance(wallet.getBalance().subtract(totalPayable));
        wallet.setUpdatedAt(LocalDateTime.now());
        walletRepository.save(wallet);

        WalletTransaction txn = new WalletTransaction();
        txn.setWalletId(wallet.getId());
        txn.setType("SPEND");
        txn.setAmount(totalPayable);
        txn.setStatus("COMPLETED");
        txn.setDescription("Auction payment completed");
        txn.setCreatedAt(LocalDateTime.now());
        txnRepository.save(txn);
    }
    public BigDecimal getAvailableBalance(Integer userId) {
        return getOrCreateWallet(userId).getAvailableBalance();
    }
}
