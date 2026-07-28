package com.artgallery.controller;

import com.artgallery.model.Auction;
import com.artgallery.model.Bid;
import com.artgallery.model.User;
import com.artgallery.model.Wallet;
import com.artgallery.repository.UserRepository;
import com.artgallery.service.AuctionService;
import com.artgallery.service.BidService;
import com.artgallery.service.WalletService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.artgallery.exception.ResourceNotFoundException;

import java.security.Principal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class BidApiController {

    private final BidService bidService;
    private final UserRepository userRepository;
    private final WalletService walletService;
    private final AuctionService auctionService;

    public BidApiController(BidService bidService,
                            UserRepository userRepository,
                            WalletService walletService,
                            AuctionService auctionService) {
        this.bidService = bidService;
        this.userRepository = userRepository;
        this.walletService = walletService;
        this.auctionService = auctionService;
    }

    @PostMapping("/bids")
    public ResponseEntity<?> placeBid(@RequestParam Long auctionId,
                                      @RequestParam Double amount,
                                      Principal principal) {
        if (principal == null) {
            return ResponseEntity.status(401).body(Map.of("message", "Please login"));
        }

        User user = userRepository.findByUsername(principal.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Logged in user not found"));

        bidService.placeBid(auctionId, amount, user);

        double newCurrentBid = bidService.getCurrentBid(auctionId);
        long totalBids = bidService.getBidCount(auctionId);

        List<Bid> recent = bidService.getRecentBids(auctionId);

        List<Map<String, Object>> recentDto = recent.stream().map(b -> {
            Map<String, Object> m = new HashMap<>();
            m.put("username", b.getUser().getUsername());
            m.put("amount", b.getAmount());
            m.put("bidTime", b.getBidTime().toString());
            return m;
        }).toList();

        Wallet wallet = walletService.getOrCreateWallet(user.getId().intValue());

        return ResponseEntity.ok(Map.of(
                "message", "Bid placed successfully",
                "currentBid", newCurrentBid,
                "totalBids", totalBids,
                "recentBids", recentDto,
                "walletBalance", wallet.getBalance(),
                "heldBalance", wallet.getHeldBalance(),
                "availableBalance", wallet.getAvailableBalance()
        ));
    }

    @GetMapping("/auctions/{id}/bids/recent")
    public ResponseEntity<?> recentBids(@PathVariable Long id) {
        List<Bid> recent = bidService.getRecentBids(id);

        List<Map<String, Object>> recentDto = recent.stream().map(b -> {
            Map<String, Object> m = new HashMap<>();
            m.put("username", b.getUser().getUsername());
            m.put("amount", b.getAmount());
            m.put("bidTime", b.getBidTime().toString());
            return m;
        }).toList();

        return ResponseEntity.ok(Map.of("recentBids", recentDto));
    }
    // FIX 9.1/9.2/9.3: lightweight status endpoint piggybacking on the SAME
    // 3-second polling interval bidnow.html already runs. Returns just enough
    // for the frontend to detect a state transition (still-live -> ended) and
    // fire the right pop-up, without re-fetching the entire auction payload.
    @GetMapping("/auctions/{id}/status")
    public ResponseEntity<?> auctionStatus(@PathVariable Long id, Principal principal) {
        Auction auction = auctionService.getAuctionById(id);

        boolean isWinner = principal != null
                && auction.getWinnerId() != null
                && userRepository.findByUsername(principal.getName())
                .map(u -> u.getId().equals(auction.getWinnerId()))
                .orElse(false);

        Map<String, Object> response = new HashMap<>();
        response.put("status", auction.getStatus());
        response.put("isWinner", isWinner);
        response.put("hasWinner", auction.getWinnerId() != null);

        return ResponseEntity.ok(response);
    }
}