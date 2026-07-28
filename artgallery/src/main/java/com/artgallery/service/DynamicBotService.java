package com.artgallery.service;

import com.artgallery.model.User;
import com.artgallery.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Random;
import java.util.UUID;

@Service
public class DynamicBotService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Random random = new Random();

    public DynamicBotService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public User createDynamicBotIfNeeded() {
        String username = "bot_" + System.currentTimeMillis();

        User bot = new User();
        bot.setUsername(username);
        bot.setEmail(username + "@artverse.com");

        // FIX 1.5: was bot.setPassword("123") raw — a real DB row with an
        // unhashed credential, inconsistent with UserService.registerUser()
        // which correctly encodes. Now uses a random UUID (never the same
        // value twice, never known/guessable) run through the SAME
        // BCryptPasswordEncoder real users go through.— this value existing at
        // all is just for DB/entity consistency, not an actual credential
        // anyone is meant to use.
        bot.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));

        bot.setFirstName("Auto");
        bot.setLastName("Bot");
        bot.setCreatedAt(LocalDateTime.now());
        bot.setIsActive(true);
        bot.setIsBot(true);
        bot.setBotActive(true);

        double minLimit = 9000000.0;
        double maxExtra = 3000000.0;
        bot.setBotMaxBidLimit(minLimit + random.nextDouble() * maxExtra);

        return userRepository.save(bot);
    }
}