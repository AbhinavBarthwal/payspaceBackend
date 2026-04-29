package com.example.demo.service;

import com.example.demo.entity.Transaction;
import com.example.demo.entity.User;
import com.example.demo.entity.Wallet;
import com.example.demo.repository.TransactionRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class WalletService {

    private final WalletRepository        walletRepository;
    private final UserRepository          userRepository;
    private final TransactionRepository   transactionRepository;
    private final FraudDetectionService   fraudDetectionService;

    // ─── balance inquiry (NFR1: cached) ────────────────────────────────────

    @Cacheable(value = "walletBalance", key = "#walletId")
    public BigDecimal getBalance(Long walletId) {
        return walletRepository.findById(walletId)
                .orElseThrow(() -> new RuntimeException("Wallet not found"))
                .getBalance();
    }

    public Wallet getWalletById(Long walletId) {
        return walletRepository.findById(walletId)
                .orElseThrow(() -> new RuntimeException("Wallet not found"));
    }

    // ─── add funds ─────────────────────────────────────────────────────────

    @Transactional
    @CacheEvict(value = "walletBalance", key = "#walletId")
    public void addFunds(Long walletId, BigDecimal amount, String category) {
        Wallet wallet = walletRepository.findById(walletId)
                .orElseThrow(() -> new RuntimeException("Wallet not found"));

        wallet.setBalance(wallet.getBalance().add(amount));
        walletRepository.save(wallet);

        String type = amount.compareTo(BigDecimal.ZERO) >= 0 ? "CREDIT" : "DEBIT";
        String resolvedCategory = (category != null && !category.isBlank())
                ? category
                : (amount.compareTo(BigDecimal.ZERO) >= 0 ? "Top Up" : "Savings");
        String description = amount.compareTo(BigDecimal.ZERO) >= 0 ? "Funds added to wallet" : "Funds moved to savings jar";

        transactionRepository.save(Transaction.builder()
                .wallet(wallet)
                .amount(amount.abs())
                .type(type)
                .category(resolvedCategory)
                .description(description)
                .timestamp(LocalDateTime.now())
                .balanceAfter(wallet.getBalance())
                .build());
    }

    // ─── peer-to-peer transfer ──────────────────────────────────────────────

    /**
     * NFR3 – Isolation.SERIALIZABLE prevents dirty reads / phantom reads
     *         during concurrent transfers to the same wallet.
     * NFR3 – @Version on Wallet triggers OptimisticLockException if two
     *         concurrent transactions read the same version.
     * FR5  – Fraud gate: evaluate before any DB mutation.
     */
    @Transactional(isolation = Isolation.SERIALIZABLE)
    @CacheEvict(value = "walletBalance", allEntries = true)
    public FraudDetectionService.FraudResult transferFunds(
            Long senderWalletId, String receiverEmail, BigDecimal amount, String note, String category) {

        Wallet senderWallet = walletRepository.findById(senderWalletId)
                .orElseThrow(() -> new RuntimeException("Sender wallet not found"));
        String senderEmail = senderWallet.getUser().getEmail();

        // ── FR5: fraud gate ─────────────────────────────────────────────────
        FraudDetectionService.FraudResult fraud =
                fraudDetectionService.evaluate(senderEmail, receiverEmail, amount);

        if (fraud.blocked()) {
            throw new RuntimeException("Transaction blocked by fraud detection: " + fraud.summary());
        }

        // ── business logic ──────────────────────────────────────────────────
        User receiver = userRepository.findByEmail(receiverEmail)
                .orElseThrow(() -> new RuntimeException("Receiver not found"));
        Wallet receiverWallet = receiver.getWallet();

        if (senderWallet.getBalance().compareTo(amount) < 0) {
            throw new RuntimeException("Insufficient balance");
        }

        String resolvedCategory = (category != null && !category.isBlank()) ? category : "Peer Transfer";

        senderWallet.setBalance(senderWallet.getBalance().subtract(amount));
        walletRepository.save(senderWallet);

        transactionRepository.save(Transaction.builder()
                .wallet(senderWallet)
                .amount(amount)
                .type("DEBIT")
                .category(resolvedCategory)
                .description(note != null && !note.isBlank() ? note : "Transfer to " + receiverEmail)
                .counterpartyEmail(receiverEmail)
                .timestamp(LocalDateTime.now())
                .balanceAfter(senderWallet.getBalance())
                .build());

        receiverWallet.setBalance(receiverWallet.getBalance().add(amount));
        walletRepository.save(receiverWallet);

        transactionRepository.save(Transaction.builder()
                .wallet(receiverWallet)
                .amount(amount)
                .type("CREDIT")
                .category(resolvedCategory)
                .description("Transfer from " + senderEmail)
                .counterpartyEmail(senderEmail)
                .timestamp(LocalDateTime.now())
                .balanceAfter(receiverWallet.getBalance())
                .build());

        // Record for velocity tracking AFTER commit
        fraudDetectionService.recordTransaction(senderEmail, receiverEmail);

        return fraud;
    }

    // ─── history ─────────────────────────────────────────────────────────────

    public List<Transaction> getTransactionHistory(Long walletId) {
        Wallet wallet = walletRepository.findById(walletId)
                .orElseThrow(() -> new RuntimeException("Wallet not found"));
        return transactionRepository.findByWalletOrderByTimestampDesc(wallet);
    }
}