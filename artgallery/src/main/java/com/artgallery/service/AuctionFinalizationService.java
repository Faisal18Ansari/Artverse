package com.artgallery.service;

import com.artgallery.model.Auction;
import com.artgallery.model.Bid;
import com.artgallery.repository.AuctionRepository;
import com.artgallery.repository.BidRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

@Service
public class AuctionFinalizationService {

    private static final ZoneId APP_ZONE = ZoneId.of("Asia/Kolkata");

    private final AuctionRepository auctionRepository;
    private final BidRepository bidRepository;
    private final WalletService walletService;

    public AuctionFinalizationService(AuctionRepository auctionRepository,
                                      BidRepository bidRepository,
                                      WalletService walletService) {
        this.auctionRepository = auctionRepository;
        this.bidRepository = bidRepository;
        this.walletService = walletService;
    }

    // Tightened from 60000ms to 15000ms — narrows the window during which bots

    @Scheduled(fixedRate = 15000)
    public void finalizeEndedAuctions() {
        // FIX: explicit IST cutoff instead of DB NOW(). The DB host's own clock
        // (SYSTEM timezone, effectively UTC on this Aiven instance) runs ~5.5 hours
        // behind the IST wall-clock time that end_time was actually written with.
        // Passing LocalDateTime.now(APP_ZONE) makes this query use the SAME clock
        // as AuctionService.resolveStatus(), so an auction the frontend already
        // shows as "Ended" is now guaranteed to be picked up here too.
        LocalDateTime cutoff = LocalDateTime.now(APP_ZONE);
        List<Auction> unfinalized = auctionRepository.findEndedUnfinalizedAuctions(cutoff);
        if (unfinalized.isEmpty()) return;

        System.out.println("🏁 Finalizing " + unfinalized.size() + " ended auction(s)");

        for (Auction auction : unfinalized) {
            try {
                finalizeAuction(auction);
            } catch (Exception e) {
                System.out.println("🏁 Failed to finalize auction " + auction.getId() + ": " + e.getMessage());
            }
        }
    }

    @Transactional
    protected void finalizeAuction(Auction auction) {
        // Without it, the DB status column never changes from its insert-time value,
        // which is exactly why findByStatus("LIVE")
        // kept returning already-ended auctions forever.
        auction.setStatus("ENDED");

        Optional<Bid> topBidOpt =
                bidRepository.findTop1ByAuction_IdOrderByAmountDescBidTimeDesc(auction.getId());

        if (topBidOpt.isEmpty()) {
            auctionRepository.save(auction);
            System.out.println(" Auction " + auction.getId() + " ended with no bids — marked ENDED, no winner");
            return;
        }

        Bid topBid = topBidOpt.get();
        if (topBid.getUser() == null) {
            auctionRepository.save(auction);
            System.out.println(" Auction " + auction.getId() + " top bid has no associated user — marked ENDED, skipping winner assignment");
            return;
        }

        Long winnerId = topBid.getUser().getId();
        auction.setWinnerId(winnerId);
        auction.setPaymentStatus("PENDING");

        if (auction.getEndTime() != null) {
            auction.setPaymentDeadline(auction.getEndTime().plusHours(24));
        }

        auctionRepository.save(auction);

        releaseAllLosingBidderHolds(auction.getId(), winnerId);
        payoutSellerIfBotWon(auction, topBid);

        System.out.println("🏁 Auction " + auction.getId() + " finalized — winner: " + winnerId + " — status: ENDED");
    }

    private void releaseAllLosingBidderHolds(Long auctionId, Long winnerId) {
        List<Bid> allBids = bidRepository.findTop20ByAuction_IdOrderByBidTimeDesc(auctionId);

        allBids.stream()
                .filter(b -> b.getUser() != null)
                .filter(b -> !b.getUser().getId().equals(winnerId))
                .map(b -> b.getUser().getId())
                .distinct()
                .forEach(loserId -> {
                    try {
                        Optional<Bid> theirTopBid = allBids.stream()
                                .filter(b -> b.getUser() != null && b.getUser().getId().equals(loserId))
                                .max((a, b) -> Double.compare(a.getAmount(), b.getAmount()));

                        theirTopBid.ifPresent(bid ->
                                walletService.releaseAmount(loserId.intValue(), BigDecimal.valueOf(bid.getAmount()))
                        );
                    } catch (Exception e) {
                        System.out.println("💰 Failed to release hold for user " + loserId + " on auction " + auctionId + ": " + e.getMessage());
                    }
                });
    }

    private void payoutSellerIfBotWon(Auction auction, Bid winningBid) {
        if (winningBid.getUser() == null) return;
        boolean winnerIsBot = Boolean.TRUE.equals(winningBid.getUser().getIsBot());
        if (!winnerIsBot) return;
        if (auction.getSellerId() == null) return;

        try {
            walletService.transferBotWinningsToSeller(
                    winningBid.getUser().getId().intValue(),
                    auction.getSellerId().intValue(),
                    BigDecimal.valueOf(winningBid.getAmount())
            );
            System.out.println("💰 Bot " + winningBid.getUser().getUsername()
                    + " paid seller " + auction.getSellerId()
                    + " ₹" + winningBid.getAmount() + " for auction " + auction.getId());
        } catch (Exception e) {
            System.out.println("💰 Bot payout to seller failed for auction " + auction.getId() + ": " + e.getMessage());
        }
    }
}