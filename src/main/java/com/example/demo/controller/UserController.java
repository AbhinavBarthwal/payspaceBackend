package com.example.demo.controller;

import com.example.demo.entity.User;
import com.example.demo.entity.Wallet;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserRepository userRepository;
    private final TransactionRepository transactionRepository;

    /**
     * Get the currently authenticated user's profile
     */
    @GetMapping("/me")
    public ResponseEntity<?> getMe() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));
        Wallet wallet = user.getWallet();

        Map<String, Object> response = new HashMap<>();
        response.put("id", user.getId());
        response.put("name", user.getName());
        response.put("email", user.getEmail());
        response.put("walletId", wallet.getId());
        response.put("balance", wallet.getBalance());
        return ResponseEntity.ok(response);
    }

    /**
     * Search users by email (partial match, for the transfer recipient lookup)
     */
    @GetMapping("/search")
    public ResponseEntity<?> searchUser(@RequestParam String email) {
        String currentEmail = SecurityContextHolder.getContext().getAuthentication().getName();
        Optional<User> userOpt = userRepository.findByEmail(email);

        if (userOpt.isEmpty()) {
            return ResponseEntity.ok(Map.of("found", false));
        }

        User user = userOpt.get();
        // Don't reveal self
        if (user.getEmail().equalsIgnoreCase(currentEmail)) {
            return ResponseEntity.ok(Map.of("found", false, "reason", "Cannot transfer to yourself"));
        }

        Map<String, Object> result = new HashMap<>();
        result.put("found", true);
        result.put("name", user.getName());
        result.put("email", user.getEmail());
        return ResponseEntity.ok(result);
    }

    /**
     * Get all registered users (admin-style listing for demo purposes)
     */
    @GetMapping("/all")
    public ResponseEntity<?> getAllUsers() {
        List<User> users = userRepository.findAll();
        List<Map<String, Object>> result = users.stream().map(u -> {
            Map<String, Object> map = new HashMap<>();
            map.put("id", u.getId());
            map.put("name", u.getName());
            map.put("email", u.getEmail());
            map.put("walletId", u.getWallet() != null ? u.getWallet().getId() : null);
            map.put("balance", u.getWallet() != null ? u.getWallet().getBalance() : BigDecimal.ZERO);
            return map;
        }).collect(Collectors.toList());
        return ResponseEntity.ok(result);
    }

    /**
     * FR4: Monthly spending analytics for current user
     */
    @GetMapping("/analytics")
    public ResponseEntity<?> getAnalytics(@RequestParam(defaultValue = "0") int monthOffset) {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));
        Wallet wallet = user.getWallet();

        YearMonth targetMonth = YearMonth.now().minusMonths(monthOffset);
        LocalDateTime start = targetMonth.atDay(1).atStartOfDay();
        LocalDateTime end = targetMonth.atEndOfMonth().atTime(23, 59, 59);

        // Category breakdown (debits)
        List<Object[]> categoryData = transactionRepository.sumDebitsByCategory(wallet, start, end);
        List<Map<String, Object>> categories = categoryData.stream().map(row -> {
            Map<String, Object> cat = new HashMap<>();
            cat.put("category", row[0]);
            cat.put("total", row[1]);
            return cat;
        }).collect(Collectors.toList());

        BigDecimal totalIn = transactionRepository.totalCredits(wallet, start, end);
        BigDecimal totalOut = transactionRepository.totalDebits(wallet, start, end);
        BigDecimal netSavings = totalIn.subtract(totalOut);

        Map<String, Object> response = new HashMap<>();
        response.put("month", targetMonth.toString());
        response.put("totalIncoming", totalIn);
        response.put("totalOutgoing", totalOut);
        response.put("netSavings", netSavings);
        response.put("categoryBreakdown", categories);

        return ResponseEntity.ok(response);
    }
}
