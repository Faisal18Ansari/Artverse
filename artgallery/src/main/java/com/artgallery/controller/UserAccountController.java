package com.artgallery.controller;

import com.artgallery.dto.ListingForm;
import com.artgallery.model.Auction;
import com.artgallery.model.CollectionItem;
import com.artgallery.model.User;
import com.artgallery.model.Wallet;
import com.artgallery.model.WalletTransaction;
import com.artgallery.repository.AuctionRepository;
import com.artgallery.repository.BidRepository;
import com.artgallery.service.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.bind.annotation.RequestParam;
import java.security.Principal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import com.artgallery.model.ShippingAddress;
import com.artgallery.service.ShippingAddressService;
import jakarta.validation.Valid;
import org.springframework.validation.BindingResult;

@Controller
public class UserAccountController {

    private final UserService userService;
    private final AuctionRepository auctionRepository;
    private final BidRepository bidRepository;
    private final AuctionService auctionService;
    private final WalletService walletService;
    private final ArtworkService artworkService;
    private final CollectionService collectionService;
    private final ListingService listingService;
    private final ShippingAddressService shippingAddressService;
    public UserAccountController(
            UserService userService,
            AuctionRepository auctionRepository,
            BidRepository bidRepository,
            AuctionService auctionService,
            WalletService walletService,
            ArtworkService artworkService,
            CollectionService collectionService,
            ListingService listingService,
            ShippingAddressService shippingAddressService
    ) {
        this.userService = userService;
        this.auctionRepository = auctionRepository;
        this.bidRepository = bidRepository;
        this.auctionService = auctionService;
        this.walletService = walletService;
        this.artworkService = artworkService;
        this.collectionService = collectionService;
        this.listingService = listingService;
        this.shippingAddressService = shippingAddressService;
    }

    @GetMapping("/account")
    public String accountPage(
            @RequestParam(defaultValue = "dashboard") String section,
            @RequestParam(required = false) Long checkoutAuctionId,
            @RequestParam(required = false) Long detailAuctionId,
            Model model,
            Principal principal
    ) {
        if (principal == null) {
            return "redirect:/login";
        }

        String username = principal.getName();
        User user = userService.findByUsername(username);
        model.addAttribute("user", user);

        Wallet wallet = walletService.getOrCreateWallet(user.getId().intValue());
        List<WalletTransaction> txns = walletService.getRecentTransactions(wallet.getId());

        model.addAttribute("wallet", wallet);
        model.addAttribute("walletTxns", txns);
        model.addAttribute("totalAdded", walletService.getTotalAdded(wallet.getId()));
        model.addAttribute("totalSpent", walletService.getTotalSpent(wallet.getId()));
        model.addAttribute("walletBalance", wallet.getBalance());

        long bidsCount = bidRepository.countByUser_Id(user.getId());
        long purchasedCount = auctionRepository.countByWinnerId(user.getId());

        model.addAttribute("bidsCount", bidsCount);
        model.addAttribute("purchasedCount", purchasedCount);

        // FIX: explicit IST cutoff — see AuctionRepository comment block for why
        // DB NOW() can't be trusted for these comparisons.
        LocalDateTime cutoff = LocalDateTime.now(ZoneId.of("Asia/Kolkata"));

        List<Auction> recentPurchases = auctionRepository.findRecentWins(user.getId(), 2, cutoff);
        recentPurchases = recentPurchases.stream()
                .map(a -> auctionService.getAuctionById(a.getId()))
                .toList();
        model.addAttribute("recentPurchases", recentPurchases);

        List<Auction> activeListings = auctionRepository.findActiveAuctionsBySellerLimited(user.getId(), 2, cutoff);
        activeListings = activeListings.stream()
                .map(a -> auctionService.getAuctionById(a.getId()))
                .toList();
        model.addAttribute("activeListings", activeListings);

        model.addAttribute("listingCount", auctionRepository.countBySellerId(user.getId()));
        model.addAttribute("collectionCategories", artworkService.getAllCategories());

        List<CollectionItem> myCollection = collectionService.getMyCollection(user.getId(), null, null, "latest");
        model.addAttribute("myCollection", myCollection);

        model.addAttribute("myListings", listingService.getMyListings(user.getId()));
        model.addAttribute("listingForm", new ListingForm());

        List<Auction> resultAuctions = auctionService.getResultAuctionsForUser(user.getId());
        model.addAttribute("resultAuctions", resultAuctions);
        model.addAttribute("pendingResultsCount",
                resultAuctions.stream().filter(a -> "PAYMENT_PENDING".equals(a.getResultStatus())).count());

        ShippingAddress shippingAddress = shippingAddressService.getByUserId(user.getId());
        if (shippingAddress == null) {
            shippingAddress = new ShippingAddress();
        }
        model.addAttribute("shippingAddress", shippingAddress);

        if (checkoutAuctionId != null) {
            Auction checkoutAuction = auctionService.getCheckoutAuction(checkoutAuctionId, user.getId());
            model.addAttribute("checkoutAuction", checkoutAuction);
        }

        if (detailAuctionId != null) {
            Auction detailAuction = auctionService.getCheckoutAuction(detailAuctionId, user.getId());
            model.addAttribute("detailAuction", detailAuction);
        }

        model.addAttribute("activeSection", section);
        return "useraccount";
    }

    @PostMapping("/account/listings/create")
    public String createListing(@Valid @ModelAttribute("listingForm") ListingForm listingForm,
                                BindingResult bindingResult,
                                Principal principal,
                                RedirectAttributes redirectAttributes) {
        if (principal == null) {
            return "redirect:/login";
        }

        // FIX 5.2: @Valid triggers Bean Validation on every constraint added to
        // ListingForm above. If ANY field fails, bindingResult.hasErrors() is
        // true and we never call the service — no bad data ever reaches
        // createListing()/the DB. We collect every failing field's message
        // (not just the first one) so the user sees all problems at once
        // instead of fixing them one at a time across multiple submits.
        if (bindingResult.hasErrors()) {
            String errors = bindingResult.getFieldErrors().stream()
                    .map(err -> err.getField() + ": " + err.getDefaultMessage())
                    .collect(java.util.stream.Collectors.joining(" | "));
            redirectAttributes.addFlashAttribute("listingError", errors);
            redirectAttributes.addFlashAttribute("listingForm", listingForm);
            return "redirect:/account?section=listings";
        }

        // FIX 5.2 : durationDays and startDate individually
        // pass @Min/@Max/@FutureOrPresent, but their COMBINATION can still be
        // nonsensical in ways Bean Validation can't express on a single field
        // (e.g. cross-field checks aren't what @NotNull etc. are for). Explicit
        // guard here catches anything the annotations structurally can't.
        if (listingForm.getBidIncrement() != null && listingForm.getStartingBid() != null
                && listingForm.getBidIncrement() > listingForm.getStartingBid()) {
            redirectAttributes.addFlashAttribute("listingError",
                    "Bid increment cannot be greater than the starting bid.");
            return "redirect:/account?section=listings";
        }

        try {
            listingService.createListing(principal.getName(), listingForm);
            redirectAttributes.addFlashAttribute("listingSuccess", "Listing created successfully.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("listingError", e.getMessage());
        }

        return "redirect:/account?section=listings";
    }
    @PostMapping("/account/result/pay")
    public String payForWonAuction(@RequestParam Long auctionId,
                                   Principal principal,
                                   RedirectAttributes redirectAttributes) {
        if (principal == null) {
            return "redirect:/login";
        }

        User user = userService.findByUsername(principal.getName());
        Auction auction = auctionService.getCheckoutAuction(auctionId, user.getId());

        if ("EXPIRED".equals(auction.getResultStatus())) {
            redirectAttributes.addFlashAttribute("listingError", "Payment window has expired.");
            return "redirect:/account?section=result";
        }

        auctionService.markAuctionPaid(auction);
        redirectAttributes.addFlashAttribute("listingSuccess", "Payment completed successfully.");
        return "redirect:/account?section=result&detailAuctionId=" + auctionId;
    }
    @PostMapping("/account/shipping/save")
    public String saveShippingAddress(@ModelAttribute ShippingAddress shippingAddress,
                                      Principal principal,
                                      RedirectAttributes redirectAttributes) {
        if (principal == null) {
            return "redirect:/login";
        }

        try {
            User user = userService.findByUsername(principal.getName());
            shippingAddressService.upsert(user.getId(), shippingAddress);
            redirectAttributes.addFlashAttribute("listingSuccess", "Shipping address saved successfully.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("listingError", "Failed to save shipping address.");
        }

        return "redirect:/account?section=shipping";
    }
}