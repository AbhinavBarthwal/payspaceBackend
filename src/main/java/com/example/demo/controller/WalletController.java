package com.example.demo.controller;

import com.example.demo.dto.AddFundsRequest;
import com.example.demo.dto.TransferRequest;
import com.example.demo.entity.Transaction;
import com.example.demo.entity.Wallet;
import com.example.demo.service.FraudDetectionService;
import com.example.demo.service.WalletService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import com.example.demo.repository.UserRepository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/wallet")
@RequiredArgsConstructor
public class WalletController {

    private final WalletService    walletService;
    private final UserRepository   userRepository;

    private String currentEmail() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    @GetMapping("/balance")
    public ResponseEntity<?> getBalance() {
        var user   = userRepository.findByEmail(currentEmail()).orElseThrow();
        Wallet wallet = user.getWallet();
        return ResponseEntity.ok(Map.of(
                "walletId", wallet.getId(),
                "balance",  wallet.getBalance(),
                "currency", "INR"
        ));
    }

    @PostMapping("/add-funds")
    public ResponseEntity<?> addFunds(@RequestBody AddFundsRequest request) {
        var user = userRepository.findByEmail(currentEmail()).orElseThrow();
        walletService.addFunds(user.getWallet().getId(), request.getAmount(), request.getCategory());
        var fresh = userRepository.findByEmail(currentEmail()).orElseThrow();
        return ResponseEntity.ok(Map.of(
                "message",    "Funds added successfully",
                "newBalance", fresh.getWallet().getBalance()
        ));
    }

    @PostMapping("/transfer")
    public ResponseEntity<?> transferFunds(@RequestBody TransferRequest request) {
        String email = currentEmail();
        if (email.equalsIgnoreCase(request.getReceiverEmail())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Cannot transfer to yourself"));
        }
        var user = userRepository.findByEmail(email).orElseThrow();

        try {
            FraudDetectionService.FraudResult fraud = walletService.transferFunds(
                    user.getWallet().getId(),
                    request.getReceiverEmail(),
                    request.getAmount(),
                    request.getNote(),
                    request.getCategory()
            );
            // Reload wallet after transfer
            var fresh = userRepository.findByEmail(email).orElseThrow();
            Map<String, Object> resp = new HashMap<>();
            resp.put("message",    "Transfer successful");
            resp.put("newBalance", fresh.getWallet().getBalance());
            if (fraud.suspicious()) {
                resp.put("fraudWarning", fraud.flags());
            }
            return ResponseEntity.ok(resp);
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/transactions")
    public ResponseEntity<?> getTransactions() {
        var user = userRepository.findByEmail(currentEmail()).orElseThrow();
        List<Transaction> txs = walletService.getTransactionHistory(user.getWallet().getId());

        List<Map<String, Object>> result = txs.stream().map(tx -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id",               tx.getId());
            m.put("amount",           tx.getAmount());
            m.put("type",             tx.getType());
            m.put("category",         tx.getCategory());
            m.put("description",      tx.getDescription());
            m.put("timestamp",        tx.getTimestamp().toString());
            m.put("counterpartyEmail",tx.getCounterpartyEmail());
            m.put("balanceAfter",     tx.getBalanceAfter());
            return m;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(result);
    }
}