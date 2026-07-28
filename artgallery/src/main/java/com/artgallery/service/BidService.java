package com.artgallery.service;

import com.artgallery.model.Auction;
import com.artgallery.model.Bid;
import com.artgallery.model.User;
import com.artgallery.repository.AuctionRepository;
import com.artgallery.repository.BidRepository;
import jakarta.transaction.Transactional;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.time.ZoneId;
import com.artgallery.exception.InvalidBidException;
import com.artgallery.exception.ResourceNotFoundException;

@Service
public class BidService {

    private final BidRepository bidRepository;
    private final AuctionRepository auctionRepository;
    private final WalletService walletService;
    private final BotService botService;

    public BidService(BidRepository bidRepository,
                      AuctionRepository auctionRepository,
                      WalletService walletService,
                      @Lazy BotService botService) {
        this.bidRepository = bidRepository;
        this.auctionRepository = auctionRepository;
        this.walletService = walletService;
        this.botService = botService;
    }

    @Transactional
    public void placeBid(Long auctionId, Double amount, User user) {
        placeBidInternal(auctionId, amount, user, false);
    }

    @Transactional
    public void placeBidFromBot(Long auctionId, Double amount, User botUser) {
        placeBidInternal(auctionId, amount, botUser, true);
    }

    private void placeBidInternal(Long auctionId, Double amount, User user, boolean isBot) {
        // FIX 3.1: findByIdForUpdate() takes a row-level PESSIMISTIC_WRITE lock on this
        // auction row. Any second concurrent call (human or bot) trying to bid on the
        // SAME auctionId will now block at this line until the first transaction commits
        // or rolls back — eliminating the read-then-write race on currentBid. This method
        // is only ever invoked from placeBid()/placeBidFromBot(), both of which are
        // already @Transactional, so the lock scope is correct — do not call
        // placeBidInternal() from anywhere that isn't already inside a transaction, or the
        // lock will not be held and this fix is silently defeated.
        Auction auction = auctionRepository.findByIdForUpdate(auctionId)
                .orElseThrow(() -> new ResourceNotFoundException("Auction not found"));

        // FIX (stale status bug): auction.getStatus() is the raw DB column, which is
        // only ever written by AuctionFinalizationService (UPCOMING/LIVE -> ENDED) and
        // never flipped from UPCOMING -> LIVE once start_time actually passes. Trusting
        // it here rejected genuinely-live auctions whose start_time had already passed
        // but whose DB status column was still "UPCOMING" from creation time. Compute
        // "is this auction live right now" directly from start_time/end_time using the
        // SAME IST clock every other live-status check in this app already uses
        // (AuctionService.resolveStatus(), AuctionRepository's :cutoff queries) instead
        // of trusting stored state.
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Kolkata"));
        boolean isCurrentlyLive =
                auction.getStartTime() != null && !now.isBefore(auction.getStartTime())
                        && auction.getEndTime() != null && !now.isAfter(auction.getEndTime());

        if (!isCurrentlyLive) {
            throw new InvalidBidException("Auction is not live");
        }
        if (user == null) {
            throw new InvalidBidException("User is required");
        }

        if (amount == null) {
            throw new InvalidBidException("Bid amount is required");
        }

        if (auction.getCurrentBid() == null || auction.getBidIncrement() == null) {
            throw new InvalidBidException("Auction bid values are not properly set");
        }

        double minimumAllowed = auction.getCurrentBid() + auction.getBidIncrement();
        if (amount < minimumAllowed) {
            throw new InvalidBidException("Bid must be at least ₹" + minimumAllowed);
        }

        Optional<Bid> topBidOpt =
                bidRepository.findTop1ByAuction_IdOrderByAmountDescBidTimeDesc(auctionId);

        if (topBidOpt.isPresent()) {
            Bid topBid = topBidOpt.get();

            if (topBid.getUser() != null
                    && topBid.getUser().getId() != null
                    && topBid.getUser().getId().equals(user.getId())) {
                throw new InvalidBidException("You are already the highest bidder");
            }
        }
        // release the previous top bidder's hold REGARDLESS of whether the
        // new bid is from a bot or a human. Only skip HOLDING funds for the bot itself
        // (bots don't need their own money reserved — see depositForBot/unlimited-style
        // funding), but releasing whoever they just outbid must always happen.
        releasePreviousHumanBidderIfAny(auctionId);
        if (!isBot) {
            holdNewHumanBidAmount(auctionId, amount, user);
        }

        Bid bid = new Bid();
        bid.setAuction(auction);
        bid.setUser(user);
        bid.setAmount(amount);
        bid.setBidTime(LocalDateTime.now());
        bidRepository.save(bid);

        auction.setCurrentBid(amount);
        auctionRepository.save(auction);

        System.out.println((isBot ? "🤖" : "👤") + " Bid placed by "
                + user.getUsername() + " amount " + amount
                + " on auction " + auctionId);

        // Human bid triggers bot reaction
        if (!isBot) {
            botService.triggerBotReaction(auctionId, user);
        }
    }
    /**
     * Releases the CURRENT top bidder's held funds, but only if that top bidder is
     * a real human (bots never had a hold in the first place — nothing to release).
     * Called BEFORE the new bid is recorded, so "current top bidder" at this point
     * is genuinely the person about to be outbid.
     */
    private void releasePreviousHumanBidderIfAny(Long auctionId) {
        Optional<Bid> topBidOpt =
                bidRepository.findTop1ByAuction_IdOrderByAmountDescBidTimeDesc(auctionId);

        if (topBidOpt.isEmpty()) return;

        Bid topBid = topBidOpt.get();
        User previousTopBidder = topBid.getUser();

        if (previousTopBidder == null) return;
        if (Boolean.TRUE.equals(previousTopBidder.getIsBot())) return; // bots have no hold to release

        try {
            walletService.releaseAmount(
                    previousTopBidder.getId().intValue(),
                    BigDecimal.valueOf(topBid.getAmount())
            );
        } catch (Exception e) {
            System.out.println("💰 Failed to release previous bidder " + previousTopBidder.getId()
                    + " on auction " + auctionId + ": " + e.getMessage());
        }
    }

    /**
     * Holds funds for a new HUMAN bid only. Bots never get funds held against them —
     * consistent with how depositForBot/BOT_MAX_BALANCE already treat bot money as
     * unlimited/untracked in the hold sense.
     */
    private void holdNewHumanBidAmount(Long auctionId, Double amount, User user) {
        walletService.holdAmount(user.getId().intValue(), BigDecimal.valueOf(amount));
    }
    public List<Bid> getRecentBids(Long auctionId) {
        return bidRepository.findTop5ByAuction_IdOrderByBidTimeDesc(auctionId);
    }

    public long getBidCount(Long auctionId) {
        return bidRepository.countByAuction_Id(auctionId);
    }

    public double getCurrentBid(Long auctionId) {
        Auction auction = auctionRepository.findById(auctionId)
                .orElseThrow(() -> new ResourceNotFoundException("Auction not found"));
        return auction.getCurrentBid();
    }
}