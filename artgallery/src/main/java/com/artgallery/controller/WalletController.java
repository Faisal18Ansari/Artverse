package com.artgallery.controller;

import com.artgallery.model.User;
import com.artgallery.repository.UserRepository;
import com.artgallery.service.WalletService;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import com.artgallery.exception.ResourceNotFoundException;

import java.math.BigDecimal;
import java.security.Principal;

@Controller
public class WalletController {

    private final WalletService walletService;
    private final UserRepository userRepository;

    public WalletController(WalletService walletService, UserRepository userRepository) {
        this.walletService = walletService;
        this.userRepository = userRepository;
    }

    @PostMapping("/wallet/deposit")
    public String deposit(@RequestParam BigDecimal amount,
                          Principal principal,
                          RedirectAttributes redirectAttributes) {
        if (principal == null) return "redirect:/login";

        User user = userRepository.findByUsername(principal.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Logged in user not found"));

        try {
            walletService.deposit(user.getId().intValue(), amount);
            redirectAttributes.addFlashAttribute("depositSuccess",
                    "₹" + amount.toPlainString() + " added to your wallet successfully!");
            return "redirect:/account?section=wallet&depositSuccess=1";

        } catch (IllegalArgumentException e) {
            // ✅ Surface validation errors back to the wallet page — no silent failures
            redirectAttributes.addFlashAttribute("depositError", e.getMessage());
            return "redirect:/account?section=wallet";
        }
    }
}